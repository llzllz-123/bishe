<template>
  <div class="page-container">
    <!-- 顶部简历切换与管理条 -->
    <div class="toolbar boss-card">
      <div class="tb-left">
        <span class="tb-label">当前简历档案：</span>
        <el-select
          v-model="selectedResumeId"
          placeholder="请选择简历"
          class="resume-select"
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
          {{ profile.hasEmbedding ? 'bge-m3 向量已就绪' : '向量待生成' }}
        </el-tag>
        <template v-if="isOwner">
          <el-switch
            :model-value="profile.resume.isPublic === 1"
            active-text="对HR公开"
            inactive-text="仅自己可见"
            @change="togglePublic"
          />
          <el-button size="small" type="primary" plain @click="openEditDrawer">编辑简历</el-button>
          <el-button
            v-if="profile.resume.isDefault !== 1"
            size="small"
            plain
            @click="setDefaultResume"
          >设为默认</el-button>
          <el-button size="small" type="danger" plain @click="deleteCurrentResume">删除简历</el-button>
        </template>
        <el-button size="small" :loading="rebuilding" @click="rebuildProfile">刷新画像与向量</el-button>
      </div>
    </div>

    <el-skeleton v-if="loading" :rows="10" animated />

    <el-empty v-else-if="!profile" description="你还没有结构化简历档案，快去上传一份简历体验 AI 解析吧">
      <el-button type="primary" @click="router.push('/resume-parse')">立即上传解析</el-button>
    </el-empty>

    <template v-else>
      <!-- 人才画像主卡 -->
      <div class="hero-profile boss-card">
        <div class="hp-left">
          <div class="avatar-circle">{{ (profile.resume.candidateName || '学').slice(0, 1) }}</div>
          <div style="min-width: 0">
            <div class="hp-name-row">
              <h2>{{ profile.resume.candidateName || '未命名求职者' }}</h2>
              <span class="tag-pill teal">{{ profile.resume.highestDegreeName }}</span>
              <span class="tag-pill">{{ jobTypeLabel(profile.resume.jobType) }}</span>
              <span class="tag-pill" v-if="profile.resume.graduationYear">{{ profile.resume.graduationYear }}届</span>
              <el-tag v-if="profile.resume.isDefault === 1" size="small" type="success">默认简历</el-tag>
            </div>
            <div class="hp-intent">
              <span>期望岗位：<strong>{{ profile.resume.expectedPosition || '待填写' }}</strong></span>
              <span class="sep">|</span>
              <span>期望城市：<strong>{{ profile.resume.expectedCity || '广州' }}</strong></span>
              <span class="sep">|</span>
              <span>期望薪资：<span class="salary-text">{{ profile.resume.expectedSalaryMin }}-{{ profile.resume.expectedSalaryMax }}K</span></span>
              <span class="sep">|</span>
              <span>工作/实习：{{ profile.resume.totalExpYears }} 年</span>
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
          <h3 class="section-title">六维综合能力画像</h3>
          <div ref="radarRef" class="chart-box"></div>
        </div>
        <div class="chart-card boss-card">
          <h3 class="section-title">标准技能分类分布（同义词已归一）</h3>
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

    <!-- 在线编辑简历抽屉 -->
    <el-drawer v-model="editDrawerVisible" title="编辑结构化简历档案" size="min(640px, 94vw)" destroy-on-close>
      <el-form v-if="editDraft" :model="editDraft" label-position="top">
        <el-row :gutter="12">
          <el-col :xs="24" :sm="12">
            <el-form-item label="简历标题"><el-input v-model="editDraft.title" /></el-form-item>
          </el-col>
          <el-col :xs="12" :sm="6">
            <el-form-item label="姓名"><el-input v-model="editDraft.candidateName" /></el-form-item>
          </el-col>
          <el-col :xs="12" :sm="6">
            <el-form-item label="最高学历">
              <el-select v-model="editDraft.highestDegreeLevel" style="width: 100%">
                <el-option :value="1" label="大专" />
                <el-option :value="2" label="本科" />
                <el-option :value="3" label="硕士" />
                <el-option :value="4" label="博士" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="期望岗位"><el-input v-model="editDraft.expectedPosition" /></el-form-item>
          </el-col>
          <el-col :xs="12" :sm="6">
            <el-form-item label="期望城市"><el-input v-model="editDraft.expectedCity" /></el-form-item>
          </el-col>
          <el-col :xs="12" :sm="6">
            <el-form-item label="求职类型">
              <el-select v-model="editDraft.jobType" style="width: 100%">
                <el-option value="CAMPUS" label="校招" />
                <el-option value="INTERN" label="实习" />
                <el-option value="FULLTIME" label="社招" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="经验年限">
              <el-input-number v-model="editDraft.totalExpYears" :min="0" :max="25" :step="0.5" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="期望最低月薪(K)">
              <el-input-number v-model="editDraft.expectedSalaryMin" :min="1" :max="100" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="期望最高月薪(K)">
              <el-input-number v-model="editDraft.expectedSalaryMax" :min="1" :max="120" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="自我评价">
          <el-input v-model="editDraft.selfSummary" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="AI 人才画像摘要">
          <el-input v-model="editDraft.profileSummary" type="textarea" :rows="2" />
        </el-form-item>

        <div style="margin-bottom: 12px">
          <div style="font-size: 13.5px; font-weight: 600; margin-bottom: 8px; display: flex; justify-content: space-between">
            <span>技能标签</span>
            <div style="display: flex; gap: 6px">
              <el-input v-model="editSkillInput" size="small" placeholder="新增技能" style="width: 130px" @keyup.enter="addEditSkill" />
              <el-button size="small" plain @click="addEditSkill">添加</el-button>
            </div>
          </div>
          <div style="display: flex; flex-wrap: wrap; gap: 6px">
            <el-tag
              v-for="(sk, idx) in editDraft.skills"
              :key="idx"
              closable
              type="success"
              @close="editDraft.skills.splice(idx, 1)"
            >{{ sk.normalizedName || sk.rawName }} ({{ sk.proficiency }})</el-tag>
          </div>
        </div>

        <div style="margin-bottom: 12px">
          <div style="font-size: 13.5px; font-weight: 600; margin-bottom: 8px">项目经历</div>
          <div v-for="(p, idx) in editDraft.projects" :key="idx" class="edit-proj-box">
            <el-input v-model="p.projectName" placeholder="项目名称" style="margin-bottom: 6px" />
            <el-input v-model="p.techStack" placeholder="技术栈" style="margin-bottom: 6px" />
            <el-input v-model="p.description" type="textarea" :rows="2" placeholder="项目描述" style="margin-bottom: 6px" />
            <el-input v-model="p.achievements" placeholder="核心成果与量化数据" />
          </div>
        </div>

        <div style="display: flex; justify-content: flex-end; gap: 10px; margin-top: 16px">
          <el-button @click="editDrawerVisible = false">取消</el-button>
          <el-button type="primary" :loading="savingEdit" @click="saveEditedResume">保存并重建画像向量</el-button>
        </div>
      </el-form>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, computed, nextTick, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import echarts from '../utils/echarts'
import { useEChart } from '../composables/useEChart'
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
const radarChart = useEChart(radarRef)
const skillChart = useEChart(skillRef)

const editDrawerVisible = ref(false)
const editDraft = ref(null)
const editSkillInput = ref('')
const savingEdit = ref(false)

const isOwner = computed(() =>
  !!profile.value?.resume && Number(profile.value.resume.userId) === Number(auth.user?.userId)
)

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
    } else {
      selectedResumeId.value = null
      profile.value = null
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

async function setDefaultResume() {
  await http.patch(`/resumes/${selectedResumeId.value}/default`)
  ElMessage.success('已设为默认简历')
  await init()
}

async function deleteCurrentResume() {
  try {
    await ElMessageBox.confirm(
      `确认永久删除简历「${profile.value.resume.title}」吗？删除后不可恢复。`,
      '删除简历确认',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  await http.delete(`/resumes/${selectedResumeId.value}`)
  ElMessage.success('简历已删除')
  await init()
}

function openEditDrawer() {
  const p = profile.value
  if (!p) return
  editDraft.value = {
    title: p.resume.title || '',
    candidateName: p.resume.candidateName || '',
    gender: p.resume.gender || '',
    age: p.resume.age || null,
    phone: p.resume.phone || '',
    email: p.resume.email || '',
    currentCity: p.resume.currentCity || '',
    highestDegreeLevel: p.resume.highestDegreeLevel || 2,
    highestDegreeName: p.resume.highestDegreeName || '本科',
    graduationYear: p.resume.graduationYear || 2027,
    totalExpYears: Number(p.resume.totalExpYears || 0),
    expectedPosition: p.resume.expectedPosition || '',
    expectedCity: p.resume.expectedCity || '广州',
    expectedSalaryMin: p.resume.expectedSalaryMin || 8,
    expectedSalaryMax: p.resume.expectedSalaryMax || 15,
    jobType: p.resume.jobType || 'CAMPUS',
    selfSummary: p.resume.selfSummary || '',
    profileSummary: p.resume.profileSummary || '',
    certificates: [...(p.certificates || [])],
    semanticTags: [...(p.semanticTags || [])],
    educations: (p.educations || []).map((e) => ({ ...e })),
    experiences: (p.experiences || []).map((x) => ({ ...x })),
    projects: (p.projects || []).map((pr) => ({ ...pr })),
    skills: (p.skills || []).map((s) => ({
      rawName: s.rawName || s.normalizedName,
      normalizedName: s.normalizedName,
      proficiency: s.proficiency || '熟悉'
    }))
  }
  editDrawerVisible.value = true
}

function addEditSkill() {
  const v = editSkillInput.value.trim()
  if (!v || !editDraft.value) return
  editDraft.value.skills.push({ rawName: v, normalizedName: v, proficiency: '熟悉' })
  editSkillInput.value = ''
}

async function saveEditedResume() {
  if (!editDraft.value || !selectedResumeId.value) return
  savingEdit.value = true
  try {
    profile.value = await http.put(`/resumes/${selectedResumeId.value}`, editDraft.value)
    const idx = resumes.value.findIndex((r) => r.id === selectedResumeId.value)
    if (idx >= 0) resumes.value[idx].title = profile.value.resume.title
    editDrawerVisible.value = false
    ElMessage.success('简历更新成功，画像与语义向量已刷新')
    await nextTick()
    renderCharts()
  } finally {
    savingEdit.value = false
  }
}

function renderCharts() {
  if (!profile.value) return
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

onMounted(init)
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
.tb-left,
.tb-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.resume-select {
  width: 260px;
  max-width: 100%;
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
  min-width: 0;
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
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
}
.sep {
  margin: 0 6px;
  color: #cbd5e1;
}
.hp-summary {
  margin: 10px 0;
  font-size: 13.5px;
  color: #475569;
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
  min-width: 0;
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
  min-width: 0;
}
.norm-skill-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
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
  flex-wrap: wrap;
  gap: 6px;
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
  color: #475569;
  line-height: 1.6;
}
.tl-ach {
  margin-top: 6px;
  font-size: 12.5px;
  color: #d97706;
}
.edit-proj-box {
  padding: 10px;
  background: #f8fafc;
  border: 1px solid var(--border-light);
  border-radius: 8px;
  margin-bottom: 10px;
}
@media (max-width: 900px) {
  .hero-profile {
    flex-direction: column;
    align-items: flex-start;
    padding: 18px 16px;
  }
  .hp-left {
    flex-direction: column;
    gap: 12px;
  }
  .charts-grid,
  .detail-grid {
    grid-template-columns: 1fr;
  }
  .resume-select {
    width: 100%;
  }
}
</style>
