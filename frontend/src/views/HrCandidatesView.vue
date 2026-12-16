<template>
  <div class="page-container">
    <div class="hc-head boss-card">
      <div>
        <h2 style="margin: 0 0 4px; font-size: 19px">企业 HR 候选人智能排序与人才库检索</h2>
        <p style="margin: 0; font-size: 13px; color: var(--text-muted)">
          双边复用同一套六维匹配推荐引擎：既可按目标岗位一键排序全站公开简历，也支持标准技能多选与语义检索人才库。
        </p>
      </div>
      <el-button plain @click="router.push('/hr-jobs')">返回岗位工作台</el-button>
    </div>

    <div class="boss-card" style="padding: 18px 22px">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- Tab 1: 按岗位智能匹配排序 -->
        <el-tab-pane label="按目标岗位智能排序" name="rank">
          <div class="rank-toolbar">
            <div class="rt-left">
              <span class="rt-lbl">目标岗位：</span>
              <el-select
                v-model="rankJobId"
                filterable
                placeholder="选择已发布岗位"
                style="width: 340px"
                @change="loadJobCandidates"
              >
                <el-option
                  v-for="j in hrJobs"
                  :key="j.job.id"
                  :value="j.job.id"
                  :label="`${j.job.title}（${j.job.city} · ${j.job.salaryMin}-${j.job.salaryMax}K）`"
                />
              </el-select>
              <el-select v-model="rankMinScore" size="default" style="width: 120px" @change="loadJobCandidates">
                <el-option :value="0" label="不限分数" />
                <el-option :value="60" label="≥ 60 分" />
                <el-option :value="70" label="≥ 70 分" />
                <el-option :value="80" label="≥ 80 分" />
              </el-select>
              <el-switch
                v-model="rankOnlyQualified"
                active-text="仅看完全符合学历/年限"
                @change="loadJobCandidates"
              />
              <el-button type="primary" :loading="rankLoading" @click="loadJobCandidates">刷新排序</el-button>
            </div>
            <div v-if="rankMeta" class="rt-right">
              <el-tag :type="rankMeta.degraded ? 'warning' : 'success'" effect="light">
                {{ rankMeta.degraded ? '降级规则排序' : 'bge-m3 + 六维引擎' }}
              </el-tag>
              <el-tag type="info" effect="plain">
                公开人才 {{ rankMeta.totalPublicResumes }} 人 · 耗时 {{ rankMeta.elapsedMs }}ms
              </el-tag>
            </div>
          </div>

          <!-- 目标岗位技能要求速览条 -->
          <div v-if="rankMeta?.jobDetail" class="job-req-strip">
            <span class="jrs-title">岗位必需技能：</span>
            <el-tag
              v-for="s in rankMeta.jobDetail.requiredSkills"
              :key="s.id"
              size="small"
              type="success"
              effect="light"
            >{{ s.normalizedName }}</el-tag>
            <template v-if="rankMeta.jobDetail.preferredSkills?.length">
              <span class="jrs-title" style="margin-left: 10px">加分技能：</span>
              <el-tag
                v-for="s in rankMeta.jobDetail.preferredSkills"
                :key="s.id"
                size="small"
                type="warning"
                effect="plain"
              >{{ s.normalizedName }}</el-tag>
            </template>
          </div>

          <el-skeleton v-if="rankLoading" :rows="6" animated />
          <el-empty v-else-if="!rankedCandidates.length" description="暂无符合条件的公开候选人" />

          <div v-else class="cand-list">
            <div
              v-for="(c, idx) in rankedCandidates"
              :key="c.resumeId"
              class="cand-row"
              @click="openCandidateDrawer(c, rankJobId)"
            >
              <div class="cr-left">
                <div class="rank-num" :class="{ top: idx < 3 }">#{{ idx + 1 }}</div>
                <div class="cand-avatar">{{ (c.candidateName || '候').slice(0, 1) }}</div>
                <div class="cr-info">
                  <div class="cr-name-line">
                    <strong>{{ c.candidateName || '匿名候选人' }}</strong>
                    <span class="tag-pill teal">{{ c.highestDegreeName }}</span>
                    <span class="tag-pill">{{ c.schoolName || '高校毕业生' }}<template v-if="c.major"> · {{ c.major }}</template></span>
                    <span class="tag-pill">{{ c.totalExpYears }}年经验</span>
                    <span class="tag-pill">{{ c.expectedCity }} · {{ c.expectedSalaryMin }}-{{ c.expectedSalaryMax }}K</span>
                    <el-tag v-if="c.match && !c.match.qualified" type="warning" size="small">
                      约束降权 ×{{ c.match.constraintPenalty }}
                    </el-tag>
                  </div>
                  <div class="cr-pos">意向岗位：{{ c.expectedPosition || '未填写' }} — {{ c.profileSummary }}</div>
                  <div class="cr-skills" v-if="c.match">
                    <span v-for="s in (c.match.matchedRequiredSkills || []).slice(0, 5)" :key="'m-' + s" class="sk-pill hit">✓ {{ s }}</span>
                    <span v-for="s in (c.match.missingRequiredSkills || []).slice(0, 3)" :key="'x-' + s" class="sk-pill miss">✕ 缺 {{ s }}</span>
                  </div>
                </div>
              </div>
              <div class="cr-right">
                <div class="score-box" v-if="c.match">
                  <div class="sb-num">{{ c.match.totalScore.toFixed(1) }}</div>
                  <div class="sb-sub">
                    语义 {{ c.match.semanticScore.toFixed(0) }} · 技能 {{ c.match.skillScore.toFixed(0) }}
                  </div>
                </div>
                <el-button type="primary" plain size="small" @click.stop="openCandidateDrawer(c, rankJobId)">
                  画像与 AI 分析
                </el-button>
              </div>
            </div>
          </div>
        </el-tab-pane>

        <!-- Tab 2: 人才库多条件检索 -->
        <el-tab-pane label="人才库多条件检索" name="search">
          <div class="search-panel">
            <div class="sp-row">
              <el-input
                v-model="searchForm.keyword"
                clearable
                placeholder="输入关键词或语义描述，如 Spring AI、Vue 3、华南理工..."
                style="flex: 1; min-width: 260px"
                @keyup.enter="runTalentSearch"
              >
                <template #prefix><el-icon><Search /></el-icon></template>
              </el-input>
              <el-select
                v-model="searchForm.skills"
                multiple
                filterable
                collapse-tags
                collapse-tags-tooltip
                placeholder="标准技能标签多选（自动归一化）"
                style="width: 300px"
              >
                <el-option
                  v-for="sk in allSkills"
                  :key="sk.id"
                  :value="sk.canonicalName"
                  :label="sk.canonicalName"
                />
              </el-select>
              <el-radio-group v-model="searchForm.skillMatchMode" size="small">
                <el-radio-button value="ANY">满足任一</el-radio-button>
                <el-radio-button value="ALL">全部满足</el-radio-button>
              </el-radio-group>
              <el-button type="primary" :loading="searchLoading" @click="runTalentSearch">检索人才库</el-button>
              <el-button @click="resetSearch">重置</el-button>
            </div>

            <div class="sp-row secondary">
              <el-select v-model="searchForm.minDegreeLevel" placeholder="最低学历" style="width: 120px" @change="runTalentSearch">
                <el-option :value="0" label="学历不限" />
                <el-option :value="1" label="大专及以上" />
                <el-option :value="2" label="本科及以上" />
                <el-option :value="3" label="硕士及以上" />
                <el-option :value="4" label="博士" />
              </el-select>
              <el-select v-model="searchForm.expRange" placeholder="经验要求" style="width: 130px" @change="runTalentSearch">
                <el-option value="ALL" label="经验不限" />
                <el-option value="0-1" label="应届 / 1年以内" />
                <el-option value="1-3" label="1-3 年" />
                <el-option value="3+" label="3 年及以上" />
              </el-select>
              <el-select v-model="searchForm.city" placeholder="期望城市" style="width: 110px" @change="runTalentSearch">
                <el-option v-for="c in ['全部','广州','深圳','北京','上海','杭州','成都','武汉','南京','苏州']" :key="c" :value="c" :label="c === '全部' ? '城市不限' : c" />
              </el-select>
              <el-select v-model="searchForm.maxSalary" placeholder="薪资上限" style="width: 130px" @change="runTalentSearch">
                <el-option :value="0" label="期望薪资不限" />
                <el-option :value="10" label="≤ 10K" />
                <el-option :value="15" label="≤ 15K" />
                <el-option :value="20" label="≤ 20K" />
                <el-option :value="30" label="≤ 30K" />
              </el-select>
              <el-select v-model="searchForm.jobType" placeholder="求职类型" style="width: 110px" @change="runTalentSearch">
                <el-option value="ALL" label="全部类型" />
                <el-option value="CAMPUS" label="校招" />
                <el-option value="INTERN" label="实习" />
                <el-option value="FULLTIME" label="社招" />
              </el-select>
              <el-select v-model="searchForm.sortBy" placeholder="排序方式" style="width: 130px" @change="runTalentSearch">
                <el-option value="relevance" label="综合相关度" />
                <el-option value="completeness" label="档案完整度" />
                <el-option value="experience" label="工作年限" />
                <el-option value="latest" label="最近更新" />
              </el-select>
            </div>
          </div>

          <div class="search-stat-bar">
            <span>共检索到 <b>{{ searchResult.total }}</b> 位公开候选人（耗时 {{ searchResult.elapsedMs }}ms）</span>
            <div style="display: flex; gap: 8px; align-items: center">
              <el-tag v-if="searchResult.semanticSearchUsed" type="success" size="small" effect="light">
                已启用 bge-m3 语义检索增强
              </el-tag>
              <el-tag v-for="ns in searchResult.normalizedSkills" :key="ns" size="small" effect="plain">
                技能：{{ ns }}
              </el-tag>
            </div>
          </div>

          <el-skeleton v-if="searchLoading" :rows="6" animated />
          <el-empty v-else-if="!searchResult.items.length" description="没有匹配该筛选条件的公开简历，请尝试放宽条件" />

          <div v-else class="pool-grid">
            <div
              v-for="c in searchResult.items"
              :key="c.resumeId"
              class="pool-card"
              @click="openCandidateDrawer(c, rankJobId)"
            >
              <div class="pc-head">
                <div style="display: flex; gap: 10px; align-items: center">
                  <div class="cand-avatar sm">{{ (c.candidateName || '候').slice(0, 1) }}</div>
                  <div>
                    <div class="pc-name">
                      {{ c.candidateName }}
                      <span class="tag-pill teal" style="margin-left: 6px">{{ c.highestDegreeName }}</span>
                    </div>
                    <div class="pc-edu">{{ c.schoolName }} · {{ c.major }}</div>
                  </div>
                </div>
                <div class="salary-text">{{ c.expectedSalaryMin }}-{{ c.expectedSalaryMax }}K</div>
              </div>
              <div class="pc-pos">意向：{{ c.expectedPosition }} · {{ c.expectedCity }} · {{ c.totalExpYears }}年</div>
              <p class="pc-sum">{{ c.profileSummary }}</p>
              <div class="pc-skills">
                <span v-for="s in (c.skills || []).slice(0, 7)" :key="s" class="sk-mini">{{ s }}</span>
              </div>
              <div class="pc-foot">
                <span>档案完整度 {{ c.completenessScore }}%</span>
                <el-button link type="primary" size="small">查看完整画像 →</el-button>
              </div>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- 候选人完整画像 & 六维匹配分析抽屉 -->
    <el-drawer v-model="drawerVisible" title="候选人人才画像与匹配诊断" size="min(680px, 94vw)">
      <el-skeleton v-if="drawerLoading" :rows="8" animated />
      <template v-else-if="drawerProfile">
        <div class="dp-hero">
          <div class="cand-avatar lg">{{ (drawerProfile.resume.candidateName || '候').slice(0, 1) }}</div>
          <div style="flex: 1">
            <div class="dp-name-row">
              <h3>{{ drawerProfile.resume.candidateName }}</h3>
              <span class="tag-pill teal">{{ drawerProfile.resume.highestDegreeName }}</span>
              <span class="tag-pill">{{ drawerProfile.resume.expectedCity }}</span>
              <span class="salary-text">{{ drawerProfile.resume.expectedSalaryMin }}-{{ drawerProfile.resume.expectedSalaryMax }}K</span>
            </div>
            <div class="dp-sub">
              意向岗位：{{ drawerProfile.resume.expectedPosition }} · 经验 {{ drawerProfile.resume.totalExpYears }} 年 · 完整度 {{ drawerProfile.resume.completenessScore }}%
            </div>
            <p class="dp-sum">{{ drawerProfile.resume.profileSummary || drawerProfile.resume.selfSummary }}</p>
          </div>
        </div>

        <!-- 如果当前关联了目标岗位，展示六维匹配雷达 + AI 匹配分析 -->
        <div v-if="drawerMatch" class="drawer-match-box">
          <div class="dmb-head">
            <h4 style="margin: 0">与目标岗位匹配诊断（总分 {{ drawerMatch.totalScore.toFixed(1) }}）</h4>
            <el-button type="primary" size="small" :loading="drawerExplaining" @click="explainDrawerCandidate">
              {{ drawerMatch.aiExplanation ? '刷新 AI 评估' : '一键 AI 深度评估' }}
            </el-button>
          </div>
          <div class="dmb-radar-grid">
            <div ref="drawerRadarRef" class="dmb-radar"></div>
            <div class="dmb-skills">
              <div class="dmbs-line">
                <b>命中技能：</b>
                <el-tag v-for="s in drawerMatch.matchedSkills" :key="s" type="success" size="small" style="margin: 2px">{{ s }}</el-tag>
              </div>
              <div class="dmbs-line">
                <b>缺失技能：</b>
                <el-tag v-for="s in drawerMatch.missingRequiredSkills" :key="s" type="danger" size="small" style="margin: 2px">{{ s }}</el-tag>
                <span v-if="!drawerMatch.missingRequiredSkills?.length" style="color: #059669; font-size: 12px">必需技能已全部覆盖</span>
              </div>
              <div class="dmbs-rule">{{ drawerMatch.ruleSummary }}</div>
            </div>
          </div>
          <div v-if="drawerMatch.aiExplanation" class="dmb-ai">
            <div style="font-size: 11.5px; color: var(--brand-primary-dark); margin-bottom: 4px; font-weight: 600">
              AI 匹配分析（{{ drawerMatch.aiModel }}）
            </div>
            {{ drawerMatch.aiExplanation }}
          </div>
        </div>

        <h4 class="section-title" style="margin-top: 16px">标准化技能标签（{{ drawerProfile.skills?.length || 0 }}）</h4>
        <div style="display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 16px">
          <el-tag v-for="s in drawerProfile.skills" :key="s.id" effect="light">
            {{ s.normalizedName }} · {{ s.proficiency }}
          </el-tag>
        </div>

        <h4 class="section-title">教育经历</h4>
        <div v-for="e in drawerProfile.educations" :key="e.id" class="drawer-tl">
          <strong>{{ e.schoolName }} · {{ e.major }}（{{ e.degreeName }}）</strong>
          <div class="dt-meta">{{ e.startDate }} ~ {{ e.endDate }} {{ e.gpaOrRank ? '· ' + e.gpaOrRank : '' }}</div>
          <div v-if="e.description" class="dt-desc">{{ e.description }}</div>
        </div>

        <h4 class="section-title" style="margin-top: 16px">实习 / 工作经历</h4>
        <div v-for="ex in drawerProfile.experiences" :key="ex.id" class="drawer-tl">
          <strong>{{ ex.companyName }} · {{ ex.jobTitle }}</strong>
          <div class="dt-meta">{{ ex.startDate }} ~ {{ ex.endDate }}</div>
          <div class="dt-desc">{{ ex.description }}</div>
        </div>

        <h4 class="section-title" style="margin-top: 16px">项目经历</h4>
        <div v-for="p in drawerProfile.projects" :key="p.id" class="drawer-tl">
          <strong>{{ p.projectName }}（{{ p.roleName || '核心成员' }}）</strong>
          <div class="dt-meta" v-if="p.techStack">技术栈：{{ p.techStack }}</div>
          <div class="dt-desc">{{ p.description }}</div>
          <div v-if="p.achievements" class="dt-ach">成果：{{ p.achievements }}</div>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, nextTick, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useEChart } from '../composables/useEChart'
import http from '../api/request'

const route = useRoute()
const router = useRouter()

const activeTab = ref('rank')
const hrJobs = ref([])
const allSkills = ref([])

// Tab 1: Rank by job
const rankJobId = ref(null)
const rankOnlyQualified = ref(false)
const rankMinScore = ref(0)
const rankLoading = ref(false)
const rankMeta = ref(null)
const rankedCandidates = ref([])

// Tab 2: Talent pool search
const searchLoading = ref(false)
const searchForm = reactive({
  keyword: '',
  skills: [],
  skillMatchMode: 'ANY',
  minDegreeLevel: 0,
  expRange: 'ALL',
  city: '全部',
  maxSalary: 0,
  jobType: 'ALL',
  sortBy: 'relevance'
})
const searchResult = reactive({
  total: 0,
  items: [],
  normalizedSkills: [],
  semanticSearchUsed: false,
  elapsedMs: 0
})

// Detail Drawer
const drawerVisible = ref(false)
const drawerLoading = ref(false)
const drawerExplaining = ref(false)
const drawerProfile = ref(null)
const drawerMatch = ref(null)
const drawerJobId = ref(null)
const drawerRadarRef = ref(null)
const drawerRadarChart = useEChart(drawerRadarRef)
const searchLoaded = ref(false)

async function init() {
  let myJobs = await http.get('/jobs/mine')
  if (!myJobs || myJobs.length === 0) {
    const all = await http.get('/jobs', { params: { page: 1, size: 50 } })
    myJobs = all.records || []
  }
  hrJobs.value = myJobs
  allSkills.value = await http.get('/skills')

  if (hrJobs.value.length > 0) {
    const qJob = Number(route.query.jobId)
    const hit = hrJobs.value.find((j) => j.job.id === qJob)
    rankJobId.value = hit ? hit.job.id : hrJobs.value[0].job.id
    await loadJobCandidates()
  }
}

function onTabChange(tab) {
  if (tab === 'search' && !searchLoaded.value) {
    runTalentSearch()
  }
}

async function loadJobCandidates() {
  if (!rankJobId.value) return
  rankLoading.value = true
  try {
    const res = await http.get(`/hr/jobs/${rankJobId.value}/candidates`, {
      params: {
        onlyQualified: rankOnlyQualified.value,
        minScore: rankMinScore.value > 0 ? rankMinScore.value : undefined,
        topN: 30
      }
    })
    rankMeta.value = res
    rankedCandidates.value = res.items || []
  } finally {
    rankLoading.value = false
  }
}

async function runTalentSearch() {
  searchLoading.value = true
  try {
    let minExp, maxExp
    if (searchForm.expRange === '0-1') { minExp = 0; maxExp = 1 }
    else if (searchForm.expRange === '1-3') { minExp = 1; maxExp = 3 }
    else if (searchForm.expRange === '3+') { minExp = 3 }

    const res = await http.get('/hr/candidates/search', {
      params: {
        keyword: searchForm.keyword || undefined,
        skills: searchForm.skills.length ? searchForm.skills.join(',') : undefined,
        skillMatchMode: searchForm.skillMatchMode,
        minDegreeLevel: searchForm.minDegreeLevel > 0 ? searchForm.minDegreeLevel : undefined,
        minExpYears: minExp,
        maxExpYears: maxExp,
        city: searchForm.city !== '全部' ? searchForm.city : undefined,
        maxSalary: searchForm.maxSalary > 0 ? searchForm.maxSalary : undefined,
        jobType: searchForm.jobType !== 'ALL' ? searchForm.jobType : undefined,
        sortBy: searchForm.sortBy
      }
    })
    searchResult.total = res.total || 0
    searchResult.items = res.items || []
    searchResult.normalizedSkills = res.normalizedSkills || []
    searchResult.semanticSearchUsed = !!res.semanticSearchUsed
    searchResult.elapsedMs = res.elapsedMs || 0
    searchLoaded.value = true
  } finally {
    searchLoading.value = false
  }
}

function resetSearch() {
  Object.assign(searchForm, {
    keyword: '',
    skills: [],
    skillMatchMode: 'ANY',
    minDegreeLevel: 0,
    expRange: 'ALL',
    city: '全部',
    maxSalary: 0,
    jobType: 'ALL',
    sortBy: 'relevance'
  })
  runTalentSearch()
}

async function openCandidateDrawer(cand, jobId) {
  drawerVisible.value = true
  drawerLoading.value = true
  drawerProfile.value = null
  drawerMatch.value = cand.match ? { ...cand.match } : null
  drawerJobId.value = jobId || null
  try {
    drawerProfile.value = await http.get(`/resumes/${cand.resumeId}/profile`)
    if (!drawerMatch.value && drawerJobId.value) {
      drawerMatch.value = await http.get('/match/pair', {
        params: { resumeId: cand.resumeId, jobId: drawerJobId.value }
      })
    }
  } finally {
    drawerLoading.value = false
  }
  await nextTick()
  renderDrawerRadar()
}

async function explainDrawerCandidate() {
  if (!drawerProfile.value || !drawerJobId.value) return
  drawerExplaining.value = true
  try {
    const res = await http.post('/match/explain', {
      resumeId: drawerProfile.value.resume.id,
      jobId: drawerJobId.value,
      forceRefresh: !!drawerMatch.value?.aiExplanation
    })
    drawerMatch.value = res
    ElMessage.success('候选人 AI 匹配分析已更新')
  } finally {
    drawerExplaining.value = false
  }
}

function renderDrawerRadar() {
  if (!drawerMatch.value || !drawerRadarRef.value) return
  const dims = drawerMatch.value.dimensions || []
  drawerRadarChart.setOption({
    radar: {
      radius: '56%',
      axisNameGap: 6,
      indicator: dims.map((d) => ({ name: d.name, max: 100 })),
      axisName: { color: '#374151', fontSize: 11 }
    },
    tooltip: {},
    series: [
      {
        type: 'radar',
        data: [
          {
            value: dims.map((d) => Number(d.score).toFixed(1)),
            name: '匹配维度',
            areaStyle: { color: 'rgba(0, 190, 189, 0.25)' },
            lineStyle: { color: '#00bebd', width: 2 },
            itemStyle: { color: '#00a6a7' }
          }
        ]
      }
    ]
  })
}

onMounted(init)
</script>

<style scoped>
.hc-head {
  padding: 18px 24px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}
.rank-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 14px;
}
.rt-left,
.rt-right {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.rt-lbl {
  font-size: 13.5px;
  font-weight: 600;
}
.job-req-strip {
  padding: 10px 14px;
  background: #f6fbfb;
  border: 1px solid #d6efef;
  border-radius: 8px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 14px;
}
.jrs-title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
}
.cand-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.cand-row {
  padding: 16px 18px;
  border: 1px solid var(--border-light);
  border-radius: 12px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  cursor: pointer;
  transition: all 0.2s;
}
.cand-row:hover {
  border-color: var(--brand-primary);
  box-shadow: var(--shadow-hover);
}
.cr-left {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  flex: 1;
}
.rank-num {
  width: 30px;
  height: 26px;
  border-radius: 6px;
  background: #eef2f6;
  color: #4b5563;
  font-weight: 700;
  font-size: 12.5px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  margin-top: 4px;
}
.rank-num.top {
  background: linear-gradient(135deg, #00bebd, #008c95);
  color: #fff;
}
.cand-avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: linear-gradient(135deg, #00bebd, #008c95);
  color: #fff;
  font-size: 18px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.cand-avatar.sm {
  width: 38px;
  height: 38px;
  font-size: 15px;
}
.cand-avatar.lg {
  width: 56px;
  height: 56px;
  font-size: 22px;
}
.cr-name-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 15px;
}
.cr-pos {
  font-size: 13px;
  color: var(--text-secondary);
  margin-top: 6px;
}
.cr-skills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}
.sk-pill {
  font-size: 11.5px;
  padding: 2px 8px;
  border-radius: 4px;
}
.sk-pill.hit {
  background: #ecfdf5;
  color: #047857;
  border: 1px solid #a7f3d0;
}
.sk-pill.miss {
  background: #fef2f2;
  color: #b91c1c;
  border: 1px solid #fecaca;
}
.cr-right {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-shrink: 0;
}
.score-box {
  text-align: right;
}
.sb-num {
  font-size: 24px;
  font-weight: 800;
  color: var(--brand-primary-dark);
  line-height: 1.1;
}
.sb-sub {
  font-size: 11.5px;
  color: var(--text-muted);
  margin-top: 3px;
}
.search-panel {
  background: #f8fbfb;
  border: 1px solid #ddeeee;
  border-radius: 10px;
  padding: 14px 16px;
  margin-bottom: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.sp-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.search-stat-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 14px;
}
.pool-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 300px), 1fr));
  gap: 14px;
}
.pool-card {
  padding: 16px;
  border: 1px solid var(--border-light);
  border-radius: 12px;
  background: #fff;
  cursor: pointer;
  transition: all 0.2s;
}
.pool-card:hover {
  border-color: var(--brand-primary);
  box-shadow: var(--shadow-hover);
}
.pc-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
}
.pc-name {
  font-size: 15px;
  font-weight: 600;
}
.pc-edu {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 2px;
}
.pc-pos {
  font-size: 12.5px;
  color: var(--brand-primary-dark);
  font-weight: 500;
  margin-top: 10px;
}
.pc-sum {
  font-size: 12.5px;
  color: var(--text-secondary);
  line-height: 1.55;
  margin: 8px 0;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.pc-skills {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}
.sk-mini {
  font-size: 11.5px;
  padding: 2px 7px;
  border-radius: 4px;
  background: #f0f9f9;
  color: #008a8a;
  border: 1px solid #d5f0ef;
}
.pc-foot {
  margin-top: 12px;
  padding-top: 8px;
  border-top: 1px solid #f1f4f7;
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  color: var(--text-muted);
}
.dp-hero {
  display: flex;
  gap: 14px;
  align-items: flex-start;
  padding: 14px;
  border-radius: 10px;
  background: #f6fbfb;
  border: 1px solid #d9f1f0;
  margin-bottom: 14px;
}
.dp-name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.dp-name-row h3 {
  margin: 0;
  font-size: 18px;
}
.dp-sub {
  font-size: 12.5px;
  color: var(--text-secondary);
  margin-top: 6px;
}
.dp-sum {
  font-size: 13px;
  color: #4b5563;
  margin: 6px 0 0;
  line-height: 1.6;
}
.drawer-match-box {
  border: 1px solid #cdeaea;
  border-radius: 10px;
  padding: 14px;
  background: #fbfefe;
}
.dmb-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}
.dmb-radar-grid {
  display: grid;
  grid-template-columns: 260px 1fr;
  gap: 12px;
  align-items: center;
}
.dmb-radar {
  height: 210px;
  width: 100%;
}
.dmbs-line {
  font-size: 12.5px;
  margin-bottom: 6px;
}
.dmbs-rule {
  font-size: 12.5px;
  color: var(--text-secondary);
  line-height: 1.55;
  margin-top: 6px;
}
.dmb-ai {
  margin-top: 12px;
  padding: 12px;
  background: #fff;
  border: 1px solid #e2eff0;
  border-radius: 8px;
  font-size: 13px;
  line-height: 1.75;
  white-space: pre-wrap;
}
.drawer-tl {
  padding: 10px 12px;
  border-left: 3px solid var(--brand-primary);
  background: #f9fafb;
  border-radius: 0 8px 8px 0;
  margin-bottom: 10px;
  font-size: 13px;
}
.dt-meta {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 3px;
}
.dt-desc {
  margin-top: 5px;
  color: #4b5563;
  line-height: 1.6;
}
.dt-ach {
  margin-top: 4px;
  color: #d97706;
  font-size: 12.5px;
}
@media (max-width: 768px) {
  .hc-head {
    flex-wrap: wrap;
    gap: 10px;
  }
  .cand-row {
    flex-direction: column;
    align-items: flex-start;
  }
  .cr-right {
    width: 100%;
    justify-content: space-between;
  }
  .dmb-radar-grid {
    grid-template-columns: 1fr;
  }
  .rt-left :deep(.el-select),
  .sp-row :deep(.el-select) {
    width: 100% !important;
  }
}
</style>
