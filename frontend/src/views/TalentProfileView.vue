<template>
  <div class="page-container">
    <!-- 顶部简历切换与缓存状态条 -->
    <div class="toolbar boss-card">
      <div class="tb-left">
        <span class="tb-label">当前简历档案：</span>
        <el-select
          v-model="selectedResumeId"
          placeholder="请选择简历"
          style="width: 280px"
          @change="loadProfile"
        >
          <el-option
            v-for="r in resumes"
            :key="r.id"
            :value="r.id"
            :label="(r.isDefault ? '【默认】' : '') + r.title"
          />
        </el-select>
        <el-button type="primary" plain @click="router.push('/resume-parse')">
          + 上传解析新简历
        </el-button>
        <el-button
          v-if="selectedResumeId"
          type="primary"
          @click="router.push({ path: '/recommendations', query: { resumeId: selectedResumeId } })"
        >
          查看 AI 推荐岗位
        </el-button>
      </div>
      <div class="tb-right" v-if="profile">
        <el-tag :type="profile.cacheHit ? 'success' : 'info'" effect="plain">
          {{ profile.cacheHit ? 'Redis 缓存命中' : '实时计算并已缓存' }}
        </el-tag>
        <el-tag :type="profile.hasEmbedding ? 'success' : 'warning'" effect="plain">
          {{ profile.hasEmbedding ? 'bge-m3 语义向量已就绪' : '语义向量待生成' }}
        </el-tag>
        <el-switch
          :model-value="profile.resume.isPublic === 1"
          active-text="对HR公开"
          inactive-text="仅自己可见"
          @change="togglePublic"
        />
        <el-button size="small" :loading="rebuilding" @click="rebuildProfile">刷新画像与向量</el-button>
      </div>
    </div>

    <el-skeleton v-if="loading" :rows="10" animated />

    <el-empty v-else-if="!profile" description="你还没有结构化简历档案，快去上传一份简历体验 AI 解析吧">
      <el-button type="primary" @click="router.push('/resume-parse')">立即上传解析</el-button>
    </el-empty>

    <template v-else>
      <!-- BOSS直聘“牛人名片”风格人才画像主卡 -->
      <div class="hero-profile boss-card">
        <div class="hp-left">
          <div class="avatar-circle">{{ (profile.resume.candidateName || '学').slice(0, 1) }}</div>
          <div>
            <div class="hp-name-row">
              <h2>{{ profile.resume.candidateName || '未命名求职者' }}</h2>
              <span class="tag-pill teal">{{ profile.resume.highestDegreeName }}</span>
              <span class="tag-pill">{{ jobTypeLabel(profile.resume.jobType) }}</span>
              <span class="tag-pill" v-if="profile.resume.graduationYear">{{ profile.resume.graduationYear }}届</span>
            </div>
            <div class="hp-intent">
              期望岗位：<strong>{{ profile.resume.expectedPosition || '待填写' }}</strong>
              <span class="sep">|</span>
              期望城市：<strong>{{ profile.resume.expectedCity || '广州' }}</strong>
              <span class="sep">|</span>
              期望薪资：<span class="salary-text">{{ profile.resume.expectedSalaryMin }}-{{ profile.resume.expectedSalaryMax }}K</span>
              <span class="sep">|</span>
              工作/实习：{{ profile.resume.totalExpYears }} 年
            </div>
            <p class="hp-summary">{{ profile.resume.profileSummary || profile.resume.selfSummary }}</p>
            <div class="hp-tags">
              <span v-for="t in profile.semanticTags" :key="t" class="tag-pill teal"># {{ t }}</span>
            </div>
          </div>
        </div>
        <div class="hp-right">
          <el-progress
            type="dashboard"
            :percentage="profile.resume.completenessScore || 0"
            color="#00bebd"
            :width="110"
          >
            <template #default="{ percentage }">
              <div class="ring-val">{{ percentage }}%</div>
              <div class="ring-lbl">档案完整度</div>
            </template>
          </el-progress>
        </div>
      </div>

      <!-- 双 ECharts 可视化行 -->
      <div class="charts-grid">
        <div class="chart-card boss-card">
          <h3 class="section-title">六维综合能力画像（ECharts 雷达图）</h3>
          <div ref="radarRef" class="chart-box"></div>
        </div>
        <div class="chart-card boss-card">
          <h3 class="section-title">标准技能分类分布（已完成同义词归一化）</h3>
          <div ref="skillRef" class="chart-box"></div>
        </div>
      </div>

      <!-- 归一化技能明细 + 经历时间轴 -->
      <div class="detail-grid">
        <div class="boss-card pad-card">
          <h3 class="section-title">归一化技能标签矩阵（共 {{ profile.skills.length }} 项）</h3>
          <div class="norm-skill-grid">
            <div v-for="sk in profile.skills" :key="sk.id" class="ns-item">
              <div class="ns-top">
                <span class="ns-name">{{ sk.normalizedName }}</span>
                <el-tag size="small" :type="profTag(sk.proficiency)">{{ sk.proficiency }}</el-tag>
              </div>
              <div class="ns-sub">
                <span>原词：{{ sk.rawName }}</span>
                <span v-if="sk.skillId" class="mapped-ok">标准库已对齐</span>
              </div>
            </div>
          </div>

          <h3 class="section-title" style="margin-top: 22px">教育背景</h3>
          <div v-for="e in profile.educations" :key="e.id" class="timeline-card">
            <div class="tl-head">
              <strong>{{ e.schoolName }}</strong>
              <span class="tl-time">{{ e.startDate }} ~ {{ e.endDate }}</span>
            </div>
            <div class="tl-sub">{{ e.major }} · {{ e.degreeName }} <span v-if="e.gpaOrRank">· {{ e.gpaOrRank }}</span></div>
            <p v-if="e.description" class="tl-desc">{{ e.description }}</p>
          </div>

          <template v-if="profile.certificates?.length">
            <h3 class="section-title" style="margin-top: 22px">荣誉与证书</h3>
            <div style="display: flex; flex-wrap: wrap; gap: 8px">
              <el-tag v-for="c in profile.certificates" :key="c" type="warning" effect="light">{{ c }}</el-tag>
            </div>
          </template>
        </div>

        <div class="boss-card pad-card">
          <h3 class="section-title">实习 / 工作经历</h3>
          <el-empty v-if="!profile.experiences.length" description="暂无工作或实习经历" :image-size="50" />
          <div v-for="ex in profile.experiences" :key="ex.id" class="timeline-card">
            <div class="tl-head">
              <strong>{{ ex.companyName }} · {{ ex.jobTitle }}</strong>
              <span class="tl-time">{{ ex.startDate }} ~ {{ ex.endDate }}</span>
            </div>
            <p class="tl-desc">{{ ex.description }}</p>
          </div>

          <h3 class="section-title" style="margin-top: 22px">核心项目经历</h3>
          <el-empty v-if="!profile.projects.length" description="暂无项目经历" :image-size="50" />
          <div v-for="p in profile.projects" :key="p.id" class="timeline-card">
            <div class="tl-head">
              <strong>{{ p.projectName }}</strong>
              <span class="tl-time">{{ p.roleName }} {{ p.startDate ? '· ' + p.startDate : '' }}</span>
            </div>
            <div class="tl-tech" v-if="p.techStack">技术栈：{{ p.techStack }}</div>
            <p class="tl-desc">{{ p.description }}</p>
            <div v-if="p.achievements" class="tl-ach">核心成果：{{ p.achievements }}</div>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup>
import { ref, nextTick, onMounted, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as echarts from 'echarts'
import http from '../api/request'
import { useAuthStore } from '../stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const rebuilding = ref(false)
const resumes = ref([])
const selectedResumeId = ref(null)
const profile = ref(null)

const radarRef = ref(null)
const skillRef = ref(null)
let radarChart = null
let skillChart = null

function jobTypeLabel(t) {
  if (t === 'CAMPUS') return '校招应届'
  if (t === 'INTERN') return '寻求实习'
  return '全职社招'
}

function profTag(p) {
  if (p === '精通') return 'danger'
  if (p === '熟练') return 'success'
  if (p === '熟悉') return 'primary'
  return 'info'
}

async function init() {
  loading.value = true
  try {
    let list = await http.get('/resumes/mine')
    if ((!list || list.length === 0) && auth.role === 'ADMIN') {
      const pool = await http.get('/hr/candidates/search')
      list = (pool.items || []).map((c) => ({
        id: c.resumeId,
        title: `${c.candidateName} - ${c.title}`,
        isDefault: 0
      }))
    }
    resumes.value = list || []
    if (resumes.value.length > 0) {
      const qid = Number(route.query.id)
      const hit = resumes.value.find((r) => r.id === qid)
      selectedResumeId.value = hit ? hit.id : resumes.value[0].id
      await loadProfile(selectedResumeId.value)
    }
  } finally {
    loading.value = false
  }
}

async function loadProfile(id) {
  if (!id) return
  loading.value = true
  try {
    profile.value = await http.get(`/resumes/${id}/profile`)
  } finally {
    loading.value = false
  }
  await nextTick()
  renderCharts()
}

async function rebuildProfile() {
  if (!selectedResumeId.value) return
  rebuilding.value = true
  try {
    profile.value = await http.post(`/resumes/${selectedResumeId.value}/rebuild-profile`)
    ElMessage.success('已刷新人才画像、语义向量与 Redis 缓存')
    await nextTick()
    renderCharts()
  } finally {
    rebuilding.value = false
  }
}

async function togglePublic(val) {
  await http.patch(`/resumes/${selectedResumeId.value}/public`, { isPublic: val })
  profile.value.resume.isPublic = val ? 1 : 0
  ElMessage.success(val ? '已公开给企业HR检索' : '已设为仅自己可见')
}

function renderCharts() {
  if (!profile.value) return
  if (radarRef.value) {
    radarChart?.dispose()
    radarChart = echarts.init(radarRef.value)
    const radar = profile.value.abilityRadar || []
    radarChart.setOption({
      radar: {
        indicator: radar.map((item) => ({ name: item.name, max: 100 })),
        splitArea: { areaStyle: { color: ['#fff', '#f5fbfb'] } },
        axisName: { color: '#374151', fontSize: 12 }
      },
      tooltip: {},
      series: [
        {
          type: 'radar',
          data: [
            {
              value: radar.map((item) => item.value),
              name: '个人能力维度',
              areaStyle: { color: 'rgba(0, 190, 189, 0.24)' },
              lineStyle: { color: '#00bebd', width: 2 },
              itemStyle: { color: '#00a6a7' }
            }
          ]
        }
      ]
    })
  }

  if (skillRef.value) {
    skillChart?.dispose()
    skillChart = echarts.init(skillRef.value)
    const dist = profile.value.skillCategoryDistribution || {}
    const entries = Object.entries(dist)
    skillChart.setOption({
      tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
      grid: { left: 96, right: 24, top: 18, bottom: 26 },
      xAxis: { type: 'value', minInterval: 1 },
      yAxis: { type: 'category', data: entries.map(([k]) => k) },
      series: [
        {
          type: 'bar',
          barWidth: 18,
          data: entries.map(([, v]) => v),
          itemStyle: {
            borderRadius: [0, 6, 6, 0],
            color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
              { offset: 0, color: '#00d2cf' },
              { offset: 1, color: '#008c95' }
            ])
          }
        }
      ]
    })
  }
}

onMounted(init)
onUnmounted(() => {
  radarChart?.dispose()
  skillChart?.dispose()
})
</script>

<style scoped>
.toolbar {
  padding: 14px 20px;
  margin-bottom: 18px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.tb-left, .tb-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.tb-label {
  font-size: 13.5px;
  font-weight: 600;
}
.hero-profile {
  padding: 24px 28px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24px;
  margin-bottom: 18px;
  background: linear-gradient(135deg, #ffffff 65%, #ebfbfa 100%);
}
.hp-left {
  display: flex;
  gap: 20px;
  align-items: flex-start;
}
.avatar-circle {
  width: 68px;
  height: 68px;
  border-radius: 50%;
  background: linear-gradient(135deg, #00bebd, #008c95);
  color: #fff;
  font-size: 26px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.hp-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.hp-name-row h2 {
  margin: 0;
  font-size: 22px;
}
.hp-intent {
  margin-top: 8px;
  font-size: 13.5px;
  color: var(--text-secondary);
}
.sep {
  margin: 0 8px;
  color: #d1d5db;
}
.hp-summary {
  margin: 10px 0;
  font-size: 13.5px;
  color: #4b5563;
  line-height: 1.65;
}
.hp-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.ring-val {
  font-size: 20px;
  font-weight: 700;
  color: var(--brand-primary-dark);
}
.ring-lbl {
  font-size: 11px;
  color: var(--text-muted);
}
.charts-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 18px;
  margin-bottom: 18px;
}
.chart-card {
  padding: 20px;
}
.chart-box {
  height: 290px;
  width: 100%;
}
.detail-grid {
  display: grid;
  grid-template-columns: 1fr 1.15fr;
  gap: 18px;
}
.pad-card {
  padding: 20px 22px;
}
.norm-skill-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 10px;
}
.ns-item {
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid #e3f1f0;
  background: #f9fdfd;
}
.ns-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.ns-name {
  font-weight: 600;
  font-size: 13.5px;
}
.ns-sub {
  margin-top: 6px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 11.5px;
  color: var(--text-muted);
}
.mapped-ok {
  color: var(--brand-primary-dark);
  white-space: nowrap;
  flex-shrink: 0;
}
.timeline-card {
  padding: 12px 14px;
  border-left: 3px solid var(--brand-primary);
  background: #f9fafb;
  border-radius: 0 8px 8px 0;
  margin-bottom: 12px;
}
.tl-head {
  display: flex;
  justify-content: space-between;
  font-size: 14px;
}
.tl-time {
  font-size: 12px;
  color: var(--text-muted);
}
.tl-sub {
  font-size: 13px;
  color: var(--text-secondary);
  margin-top: 4px;
}
.tl-tech {
  font-size: 12.5px;
  color: var(--brand-primary-dark);
  margin-top: 4px;
}
.tl-desc {
  margin: 6px 0 0;
  font-size: 13px;
  color: #4b5563;
  line-height: 1.6;
}
.tl-ach {
  margin-top: 6px;
  font-size: 12.5px;
  color: #d97706;
}
</style>
