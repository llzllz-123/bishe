<template>
  <div class="page-container">
    <!-- 顶部控制与算法参数条 -->
    <div class="rec-header boss-card">
      <div class="rh-top">
        <div class="rh-left">
          <span class="rh-title">AI 智能岗位推荐</span>
          <el-select
            v-model="selectedResumeId"
            placeholder="请选择简历"
            style="width: 260px"
            @change="loadRecommendations(false)"
          >
            <el-option
              v-for="r in resumes"
              :key="r.id"
              :value="r.id"
              :label="(r.isDefault ? '【默认】' : '') + r.title"
            />
          </el-select>
          <el-button type="primary" :loading="loading" @click="loadRecommendations(true)">
            <el-icon><Refresh /></el-icon> 重新计算推荐
          </el-button>
          <el-button type="success" plain :loading="syncingLive" @click="syncLiveJobsByResume">
            按我的简历联网发现新岗位
          </el-button>
          <el-button v-if="auth.role === 'STUDENT'" plain @click="openDislikedDrawer">
            已屏蔽岗位管理
          </el-button>
        </div>

        <div class="rh-status" v-if="recData">
          <el-tag :type="recData.degraded ? 'warning' : 'success'" effect="light">
            {{ recData.degraded ? '规则+词典降级模式' : 'bge-m3 语义 + 六维精排' }}
          </el-tag>
          <el-tag :type="recData.cacheHit ? 'success' : 'info'" effect="plain">
            {{ recData.cacheHit ? 'Redis 缓存命中' : '实时精排' }} · {{ recData.elapsedMs }}ms
          </el-tag>
        </div>
      </div>

      <!-- 筛选条件行 -->
      <div class="rh-filters">
        <div class="rf-group">
          <span class="rf-lbl">城市</span>
          <el-select v-model="filters.city" size="small" style="width: 100px" @change="loadRecommendations(false)">
            <el-option v-for="c in cities" :key="c" :value="c" :label="c" />
          </el-select>
        </div>
        <div class="rf-group">
          <span class="rf-lbl">类型</span>
          <el-select v-model="filters.jobType" size="small" style="width: 108px" @change="loadRecommendations(false)">
            <el-option value="ALL" label="全部类型" />
            <el-option value="CAMPUS" label="校招" />
            <el-option value="INTERN" label="实习" />
            <el-option value="FULLTIME" label="社招" />
          </el-select>
        </div>
        <div class="rf-group">
          <span class="rf-lbl">全行业职能</span>
          <el-cascader
            v-model="selectedCategoryPath"
            :options="categoryCascaderOptions"
            :props="{ checkStrictly: true, value: 'name', label: 'name', children: 'children' }"
            size="small"
            clearable
            filterable
            placeholder="全行业 / 全部职能"
            style="width: 220px"
            @change="onCategoryCascadeChange"
          />
        </div>
        <div class="rf-group">
          <span class="rf-lbl">Top-N</span>
          <el-select v-model="filters.topN" size="small" style="width: 82px" @change="loadRecommendations(false)">
            <el-option :value="8" label="Top 8" />
            <el-option :value="12" label="Top 12" />
            <el-option :value="20" label="Top 20" />
          </el-select>
        </div>
        <el-switch
          v-model="filters.onlyQualified"
          active-text="仅看完全符合学历/年限"
          @change="loadRecommendations(false)"
        />
      </div>

      <!-- 当前六维权重公示条 -->
      <div class="weight-bar" v-if="recData?.weights">
        <span class="wb-title">当前六维加权公式：</span>
        <span class="wb-chip">语义相似度 {{ pct(recData.weights.semantic) }}</span>
        <span class="wb-chip">技能匹配 {{ pct(recData.weights.skill) }}</span>
        <span class="wb-chip">经历相关性 {{ pct(recData.weights.experience) }}</span>
        <span class="wb-chip">学历 {{ pct(recData.weights.education) }}</span>
        <span class="wb-chip">城市 {{ pct(recData.weights.city) }}</span>
        <span class="wb-chip">薪资 {{ pct(recData.weights.salary) }}</span>
        <span class="wb-stat">
          共评估 <b>{{ recData.totalJobsEvaluated }}</b> 个在招岗位（已过滤 {{ recData.filteredOutCount }} 个）
        </span>
      </div>
    </div>

    <!-- 降级提示横幅 -->
    <el-alert
      v-if="recData?.degraded && recData?.degradedReason"
      :title="recData.degradedReason"
      type="warning"
      show-icon
      :closable="false"
      style="margin-bottom: 16px"
    />

    <el-skeleton v-if="loading" :rows="10" animated />

    <el-empty
      v-else-if="!selectedResumeId"
      description="你还没有结构化简历档案，先上传一份简历或创建档案即可开启智能推荐"
    >
      <el-button type="primary" @click="router.push('/resume-parse')">立即上传解析简历</el-button>
    </el-empty>

    <el-empty
      v-else-if="!items.length"
      description="当前筛选条件下暂无推荐岗位，可尝试关闭「仅看完全符合」或放宽城市/职能筛选"
    >
      <el-button type="primary" @click="resetFilters">重置筛选条件</el-button>
    </el-empty>

    <!-- 主体：BOSS 风格左推荐列表 + 右六维雷达与 AI 解释 -->
    <div v-else class="split-layout">
      <!-- 左侧 Top-N 岗位卡片 -->
      <div class="list-col">
        <div
          v-for="(item, idx) in items"
          :key="item.jobId"
          class="match-card boss-card"
          :class="{ selected: activeItem?.jobId === item.jobId }"
          @click="selectItem(item)"
        >
          <div class="mc-head">
            <div class="mc-title-wrap">
              <span class="rank-badge" :class="{ top3: idx < 3 }">#{{ idx + 1 }}</span>
              <div>
                <div class="mc-title">{{ item.jobDetail?.job?.title }}</div>
                <div class="mc-company">
                  {{ item.jobDetail?.company?.shortName || item.jobDetail?.company?.name }}
                  · {{ item.jobDetail?.job?.city }} · {{ item.jobDetail?.job?.expLabel }} · {{ item.jobDetail?.job?.degreeName }}
                </div>
              </div>
            </div>
            <div class="score-pill" :class="scoreLevel(item.totalScore)">
              <div class="sp-num">{{ item.totalScore.toFixed(1) }}</div>
              <div class="sp-lbl">匹配分</div>
            </div>
          </div>

          <div class="mc-mid">
            <span class="salary-text">
              {{ item.jobDetail?.job?.salaryMin }}-{{ item.jobDetail?.job?.salaryMax }}K
              <span v-if="item.jobDetail?.job?.salaryMonths > 12" style="font-size: 12px">·{{ item.jobDetail.job.salaryMonths }}薪</span>
            </span>
            <span class="tag-pill teal">{{ jobTypeText(item.jobDetail?.job?.jobType) }}</span>
            <el-tag
              v-if="item.jobDetail?.job?.sourcePlatform && item.jobDetail.job.sourcePlatform !== 'LOCAL'"
              type="primary"
              size="small"
              effect="plain"
            >联网·{{ item.jobDetail.job.sourcePlatform }}</el-tag>
            <el-tag v-if="!item.qualified" type="warning" size="small" effect="light">
              约束降权 ×{{ item.constraintPenalty }}
            </el-tag>
            <el-tag v-if="item.aiExplanation" type="success" size="small" effect="plain">
              已有AI分析
            </el-tag>
          </div>

          <!-- 命中 / 缺失技能预览 -->
          <div class="mc-skills">
            <span
              v-for="s in (item.matchedSkills || []).slice(0, 4)"
              :key="'m-' + s"
              class="sk-chip hit"
            >✓ {{ s }}</span>
            <span
              v-for="s in (item.missingRequiredSkills || []).slice(0, 2)"
              :key="'x-' + s"
              class="sk-chip miss"
            >✕ {{ s }}</span>
          </div>

          <div class="mc-summary">{{ item.ruleSummary }}</div>

          <div class="mc-foot">
            <span class="mc-sub">
              语义 {{ item.semanticScore.toFixed(0) }} · 技能 {{ item.skillScore.toFixed(0) }} · 经历 {{ item.experienceScore.toFixed(0) }}
            </span>
            <el-button
              v-if="auth.role === 'STUDENT'"
              link
              type="info"
              size="small"
              @click.stop="markDislike(item)"
            >不感兴趣</el-button>
          </div>
        </div>
      </div>

      <!-- 右侧粘性六维评估与 AI 深度解释面板 -->
      <div class="detail-col" v-if="activeItem">
        <div class="detail-card boss-card">
          <div class="dc-head">
            <div>
              <div class="dc-badges">
                <span class="tag-pill teal">{{ jobTypeText(activeItem.jobDetail?.job?.jobType) }}</span>
                <span class="tag-pill" v-if="activeItem.jobDetail?.job?.categoryGroup">{{ activeItem.jobDetail.job.categoryGroup }}</span>
                <span class="tag-pill">{{ activeItem.jobDetail?.job?.category }}</span>
                <el-tag
                  v-if="activeItem.jobDetail?.job?.sourcePlatform && activeItem.jobDetail.job.sourcePlatform !== 'LOCAL'"
                  type="primary"
                  size="small"
                  effect="light"
                >联网实时 · {{ activeItem.jobDetail.job.sourcePlatform }}</el-tag>
                <span v-if="activeItem.rawCosineSimilarity != null" class="tag-pill">
                  bge-m3 余弦相似度 {{ activeItem.rawCosineSimilarity.toFixed(3) }}
                </span>
              </div>
              <h2 class="dc-title">{{ activeItem.jobDetail?.job?.title }}</h2>
              <div class="dc-meta">
                <span>{{ activeItem.jobDetail?.company?.name }}</span>
                <span>·</span>
                <span>{{ activeItem.jobDetail?.job?.city }} {{ activeItem.jobDetail?.job?.district }}</span>
                <span>·</span>
                <span>{{ activeItem.jobDetail?.job?.expLabel }}</span>
                <span>·</span>
                <span>{{ activeItem.jobDetail?.job?.degreeName }}及以上</span>
                <span>·</span>
                <span class="salary-text">{{ activeItem.jobDetail?.job?.salaryMin }}-{{ activeItem.jobDetail?.job?.salaryMax }}K</span>
              </div>
            </div>
            <el-progress
              type="dashboard"
              :percentage="Math.round(activeItem.totalScore)"
              :color="scoreColor(activeItem.totalScore)"
              :width="98"
            >
              <template #default>
                <div class="ring-score">{{ activeItem.totalScore.toFixed(1) }}</div>
                <div class="ring-text">综合匹配</div>
              </template>
            </el-progress>
          </div>

          <!-- 软硬约束警告 -->
          <el-alert
            v-if="activeItem.constraintWarnings?.length"
            type="warning"
            show-icon
            :closable="false"
            style="margin-top: 12px"
          >
            <template #title>软硬约束降权提醒（综合惩罚系数 ×{{ activeItem.constraintPenalty }}）</template>
            <div v-for="(w, i) in activeItem.constraintWarnings" :key="i" style="font-size: 12.5px">• {{ w }}</div>
          </el-alert>

          <!-- 快捷操作栏 -->
          <div class="dc-actions">
            <el-button
              v-if="auth.role === 'STUDENT'"
              :type="activeItem.jobDetail?.applied ? 'success' : 'primary'"
              :disabled="activeItem.jobDetail?.applied"
              :loading="applying"
              @click="applyRecommendedJob(activeItem)"
            >
              {{ activeItem.jobDetail?.applied ? '✓ 已投递简历' : '一键投递简历' }}
            </el-button>
            <el-button
              type="primary"
              plain
              @click="goAdvice(activeItem)"
            >
              生成该岗位 STAR 简历完善建议
            </el-button>
            <el-button
              v-if="auth.role === 'STUDENT'"
              :type="activeItem.jobDetail?.favorited ? 'warning' : 'default'"
              plain
              @click="toggleFavorite(activeItem)"
            >
              <el-icon><Star /></el-icon>
              {{ activeItem.jobDetail?.favorited ? '已收藏' : '收藏职位' }}
            </el-button>
            <el-button
              v-if="auth.role === 'STUDENT'"
              plain
              @click="markDislike(activeItem)"
            >
              不感兴趣（移出推荐）
            </el-button>
            <el-link
              v-if="activeItem.jobDetail?.job?.sourceUrl"
              :href="activeItem.jobDetail.job.sourceUrl"
              target="_blank"
              type="primary"
              style="margin-left: auto; font-size: 13px"
            >查看原始招聘来源 ↗</el-link>
          </div>

          <el-divider />

          <!-- 六维匹配雷达图 + 分项进度条 -->
          <h3 class="section-title">六维加权匹配拆解（ECharts 雷达图）</h3>
          <div class="radar-section">
            <div ref="radarRef" class="radar-box"></div>
            <div class="dim-bars">
              <div v-for="d in activeItem.dimensions" :key="d.name" class="dim-row">
                <div class="dim-label">
                  <span>{{ d.name }}</span>
                  <span class="dim-right">
                    <b>{{ Number(d.score).toFixed(1) }}</b>
                    <small>（权重 {{ pct(d.weight) }}）</small>
                  </span>
                </div>
                <el-progress
                  :percentage="Math.min(100, Math.round(d.score))"
                  :stroke-width="8"
                  :show-text="false"
                  :color="scoreColor(d.score)"
                />
              </div>
            </div>
          </div>

          <!-- 技能命中与差距项 -->
          <div class="skill-diff-box">
            <h3 class="section-title">技能命中与差距项对照</h3>
            <div class="sd-row">
              <span class="sd-key">命中必需技能：</span>
              <div class="sd-tags">
                <el-tag v-for="s in activeItem.matchedRequiredSkills" :key="s" type="success" effect="light">✓ {{ s }}</el-tag>
                <span v-if="!activeItem.matchedRequiredSkills?.length" class="muted-none">暂无直接命中</span>
              </div>
            </div>
            <div class="sd-row">
              <span class="sd-key">缺失必需技能：</span>
              <div class="sd-tags">
                <el-tag v-for="s in activeItem.missingRequiredSkills" :key="s" type="danger" effect="light">✕ {{ s }}</el-tag>
                <span v-if="!activeItem.missingRequiredSkills?.length" class="ok-none">必需技能已全部覆盖！</span>
              </div>
            </div>
            <div class="sd-row" v-if="activeItem.matchedPreferredSkills?.length || activeItem.missingPreferredSkills?.length">
              <span class="sd-key">加分技能状态：</span>
              <div class="sd-tags">
                <el-tag v-for="s in activeItem.matchedPreferredSkills" :key="'mp-' + s" type="primary" effect="light">★ {{ s }}</el-tag>
                <el-tag v-for="s in activeItem.missingPreferredSkills" :key="'xp-' + s" type="info" effect="plain">○ {{ s }}</el-tag>
              </div>
            </div>
          </div>

          <!-- 秒级规则结论 + 按需 AI 深度分析 -->
          <div class="explain-box">
            <div class="eb-head">
              <h3 class="section-title" style="margin: 0">匹配原因分析（防幻觉溯源）</h3>
              <div class="eb-btns">
                <el-tag v-if="activeItem.aiModel" :type="activeItem.degraded ? 'warning' : 'success'" size="small">
                  {{ activeItem.aiModel }}
                </el-tag>
                <el-tag v-if="activeItem.aiExplanationCached" type="info" size="small" effect="plain">
                  缓存复用
                </el-tag>
                <el-button
                  type="primary"
                  size="small"
                  :loading="explainingJobId === activeItem.jobId"
                  @click="runAiExplain(!!activeItem.aiExplanation)"
                >
                  {{ activeItem.aiExplanation ? '重新生成 AI 深度分析' : '一键生成 DeepSeek 深度分析' }}
                </el-button>
              </div>
            </div>

            <div class="rule-quote">
              <span class="rq-tag">秒级规则总结</span>
              {{ activeItem.ruleSummary }}
            </div>

            <div v-if="activeItem.aiExplanation" class="ai-explain-body">
              {{ activeItem.aiExplanation }}
            </div>
            <div v-else class="ai-explain-empty">
              点击上方「一键生成 DeepSeek 深度分析」，系统将严格基于你的真实简历项目片段与后端六维得分生成防幻觉匹配报告并持久化缓存。
            </div>
          </div>

          <!-- 岗位 JD 原文折叠参考 -->
          <el-collapse style="margin-top: 16px">
            <el-collapse-item title="展开查看完整岗位职责与任职要求（JD 原文）" name="jd">
              <div class="jd-sub-title">岗位职责</div>
              <pre class="jd-pre">{{ activeItem.jobDetail?.job?.description }}</pre>
              <div class="jd-sub-title" style="margin-top: 10px">任职要求</div>
              <pre class="jd-pre">{{ activeItem.jobDetail?.job?.requirements }}</pre>
            </el-collapse-item>
          </el-collapse>
        </div>
      </div>
    </div>

    <!-- 已屏蔽（不感兴趣）岗位管理抽屉 -->
    <el-drawer v-model="dislikedDrawer" title="已屏蔽岗位管理（取消后恢复推荐）" size="min(460px, 94vw)">
      <el-skeleton v-if="dislikedLoading" :rows="4" animated />
      <el-empty v-else-if="!dislikedJobs.length" description="暂无已屏蔽岗位" :image-size="60" />
      <div v-else style="display: flex; flex-direction: column; gap: 10px">
        <div v-for="dj in dislikedJobs" :key="dj.job.id" class="disliked-row">
          <div style="min-width: 0">
            <div style="font-weight: 600; font-size: 14px">{{ dj.job.title }}</div>
            <div style="font-size: 12px; color: var(--text-muted); margin-top: 2px">
              {{ dj.company?.name }} · {{ dj.job.city }} · {{ dj.job.salaryMin }}-{{ dj.job.salaryMax }}K
            </div>
          </div>
          <el-button size="small" type="primary" plain @click="undoDislike(dj.job.id)">恢复推荐</el-button>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, nextTick, onMounted, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useEChart } from '../composables/useEChart'
import http from '../api/request'
import { useAuthStore } from '../stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const cities = ['全部', '广州', '深圳', '北京', '上海', '杭州', '成都', '武汉', '南京', '苏州', '远程']
const categoryCascaderOptions = ref([])
const selectedCategoryPath = ref([])

const resumes = ref([])
const selectedResumeId = ref(null)
const loading = ref(false)
const applying = ref(false)
const syncingLive = ref(false)
const explainingJobId = ref(null)
const recData = ref(null)
const items = ref([])
const activeItem = ref(null)

const dislikedDrawer = ref(false)
const dislikedLoading = ref(false)
const dislikedJobs = ref([])

const filters = reactive({
  city: '全部',
  jobType: 'ALL',
  categoryGroup: '全部',
  category: '全部',
  onlyQualified: false,
  topN: 12
})

const radarRef = ref(null)
const radarChart = useEChart(radarRef)
let recAbortCtrl = null

function pct(w) {
  return Math.round((Number(w) || 0) * 100) + '%'
}

function jobTypeText(t) {
  if (t === 'CAMPUS') return '校招'
  if (t === 'INTERN') return '实习'
  return '社招'
}

function scoreLevel(s) {
  if (s >= 80) return 'high'
  if (s >= 65) return 'mid'
  return 'low'
}

function scoreColor(s) {
  if (s >= 80) return '#00bebd'
  if (s >= 65) return '#3b82f6'
  return '#f59e0b'
}

async function init() {
  loading.value = true
  try {
    const catData = await http.get('/categories/tree')
    categoryCascaderOptions.value = catData.tree || []

    let list = await http.get('/resumes/mine')
    // Admin preview convenience: fall back to public talent pool resumes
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
      const qid = Number(route.query.resumeId)
      const hit = resumes.value.find((r) => r.id === qid)
      selectedResumeId.value = hit ? hit.id : resumes.value[0].id
      await loadRecommendations(false)
    }
  } finally {
    loading.value = false
  }
}

function onCategoryCascadeChange(val) {
  if (!val || val.length === 0) {
    filters.categoryGroup = '全部'
    filters.category = '全部'
  } else if (val.length === 1) {
    filters.categoryGroup = val[0]
    filters.category = '全部'
  } else {
    filters.categoryGroup = val[0]
    filters.category = val[1]
  }
  loadRecommendations(false)
}

async function syncLiveJobsByResume() {
  if (!selectedResumeId.value) return
  syncingLive.value = true
  try {
    const res = await http.post('/sync/by-resume', { resumeId: selectedResumeId.value })
    ElMessage.success(
      `已按简历方向「${res.inferredCategoryGroup} · ${res.inferredCategory}」联网同步：抓取 ${res.fetchedCount} 条，新增 ${res.insertedCount} 条，更新 ${res.updatedCount} 条！`
    )
    await loadRecommendations(true)
  } finally {
    syncingLive.value = false
  }
}

async function loadRecommendations(forceRefresh = false) {
  if (!selectedResumeId.value) return
  if (recAbortCtrl) {
    recAbortCtrl.abort()
  }
  recAbortCtrl = new AbortController()
  const signal = recAbortCtrl.signal
  loading.value = true
  try {
    const data = await http.get('/match/recommendations', {
      signal,
      params: {
        resumeId: selectedResumeId.value,
        city: filters.city,
        jobType: filters.jobType,
        categoryGroup: filters.categoryGroup,
        category: filters.category,
        onlyQualified: filters.onlyQualified,
        topN: filters.topN,
        forceRefresh
      }
    })
    recData.value = data
    items.value = data.items || []
    activeItem.value = items.value.length > 0 ? items.value[0] : null
  } catch (err) {
    if (err?.code === 'ERR_CANCELED') return
    throw err
  } finally {
    if (recAbortCtrl?.signal === signal) {
      loading.value = false
    }
  }
  await nextTick()
  renderRadar()
}

async function selectItem(item) {
  activeItem.value = item
  await nextTick()
  renderRadar()
}

function resetFilters() {
  filters.city = '全部'
  filters.jobType = 'ALL'
  filters.categoryGroup = '全部'
  filters.category = '全部'
  selectedCategoryPath.value = []
  filters.onlyQualified = false
  loadRecommendations(false)
}

async function runAiExplain(forceRefresh = false) {
  if (!activeItem.value || !selectedResumeId.value) return
  const targetJobId = activeItem.value.jobId
  const targetResumeId = selectedResumeId.value
  explainingJobId.value = targetJobId
  try {
    const res = await http.post('/match/explain', {
      resumeId: targetResumeId,
      jobId: targetJobId,
      forceRefresh
    })
    // Guard against async race condition when user switches job cards while LLM is streaming
    const targetItem = items.value.find((x) => x.jobId === targetJobId)
    if (targetItem) {
      targetItem.aiExplanation = res.aiExplanation
      targetItem.aiModel = res.aiModel
      targetItem.aiExplanationCached = res.aiExplanationCached
      targetItem.degraded = res.degraded
    }
    if (activeItem.value?.jobId === targetJobId) {
      activeItem.value.aiExplanation = res.aiExplanation
      activeItem.value.aiModel = res.aiModel
      activeItem.value.aiExplanationCached = res.aiExplanationCached
      activeItem.value.degraded = res.degraded
    }
    ElMessage.success(res.aiExplanationCached ? '已读取缓存的 AI 深度匹配分析' : 'AI 深度匹配分析已生成')
  } finally {
    if (explainingJobId.value === targetJobId) {
      explainingJobId.value = null
    }
  }
}

async function applyRecommendedJob(item) {
  applying.value = true
  try {
    const res = await http.post('/applications', {
      jobId: item.jobId,
      resumeId: selectedResumeId.value
    })
    if (item.jobDetail) item.jobDetail.applied = true
    ElMessage.success(`简历已投递！系统已保存 ${Number(res.matchScoreSnapshot || item.totalScore).toFixed(1)} 分匹配快照`)
  } finally {
    applying.value = false
  }
}

async function toggleFavorite(item) {
  const res = await http.post(`/jobs/${item.jobId}/behavior`, { action: 'FAVORITE' })
  if (item.jobDetail) item.jobDetail.favorited = res.active
  ElMessage.success(res.active ? '已收藏该岗位' : '已取消收藏')
}

async function markDislike(item) {
  await http.post(`/jobs/${item.jobId}/behavior`, { action: 'DISLIKE' })
  ElMessage.success('已移出推荐，可随时在右上角「已屏蔽岗位管理」中恢复')
  items.value = items.value.filter((x) => x.jobId !== item.jobId)
  if (activeItem.value?.jobId === item.jobId) {
    activeItem.value = items.value.length > 0 ? items.value[0] : null
    await nextTick()
    renderRadar()
  }
}

async function openDislikedDrawer() {
  dislikedDrawer.value = true
  dislikedLoading.value = true
  try {
    dislikedJobs.value = (await http.get('/jobs/disliked')) || []
  } finally {
    dislikedLoading.value = false
  }
}

async function undoDislike(jobId) {
  await http.post(`/jobs/${jobId}/behavior`, { action: 'DISLIKE' })
  dislikedJobs.value = dislikedJobs.value.filter((j) => j.job.id !== jobId)
  ElMessage.success('已取消屏蔽，正在刷新推荐列表')
  await loadRecommendations(true)
}

function goAdvice(item) {
  router.push({
    path: '/resume-advice',
    query: { resumeId: selectedResumeId.value, jobId: item.jobId }
  })
}

function renderRadar() {
  if (!activeItem.value || !radarRef.value) return
  const dims = activeItem.value.dimensions || []
  radarChart.setOption({
    radar: {
      radius: '66%',
      indicator: dims.map((d) => ({ name: d.name, max: 100 })),
      splitArea: { areaStyle: { color: ['#ffffff', '#f3fbfb'] } },
      axisName: { color: '#374151', fontSize: 12 }
    },
    tooltip: {},
    series: [
      {
        type: 'radar',
        data: [
          {
            value: dims.map((d) => Number(d.score).toFixed(1)),
            name: '六维匹配得分',
            areaStyle: { color: 'rgba(0, 190, 189, 0.25)' },
            lineStyle: { color: '#00bebd', width: 2.2 },
            itemStyle: { color: '#00a6a7' }
          }
        ]
      }
    ]
  })
}

onMounted(() => {
  init()
})

onUnmounted(() => {
  if (recAbortCtrl) recAbortCtrl.abort()
})
</script>

<style scoped>
.rec-header {
  padding: 16px 20px;
  margin-bottom: 16px;
}
.rh-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.rh-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.rh-title {
  font-size: 17px;
  font-weight: 700;
  color: var(--text-main);
}
.rh-status {
  display: flex;
  align-items: center;
  gap: 8px;
}
.rh-filters {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--border-light);
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
}
.rf-group {
  display: flex;
  align-items: center;
  gap: 6px;
}
.rf-lbl {
  font-size: 12.5px;
  color: var(--text-muted);
}
.weight-bar {
  margin-top: 12px;
  padding: 8px 12px;
  background: #f6fbfb;
  border: 1px solid #d9f1f0;
  border-radius: 8px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12px;
}
.wb-title {
  color: var(--brand-primary-dark);
  font-weight: 600;
}
.wb-chip {
  padding: 2px 8px;
  border-radius: 12px;
  background: #fff;
  border: 1px solid #d7eceb;
  color: var(--text-secondary);
}
.wb-stat {
  margin-left: auto;
  color: var(--text-muted);
}
.split-layout {
  display: grid;
  grid-template-columns: 440px 1fr;
  gap: 18px;
  align-items: start;
}
.list-col {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.match-card {
  padding: 15px 16px;
  cursor: pointer;
  border: 1.5px solid transparent;
}
.match-card.selected {
  border-color: var(--brand-primary);
  box-shadow: 0 6px 20px rgba(0, 190, 189, 0.16);
}
.mc-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
}
.mc-title-wrap {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}
.rank-badge {
  width: 28px;
  height: 24px;
  border-radius: 6px;
  background: #eef2f6;
  color: #4b5563;
  font-size: 12px;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  margin-top: 2px;
}
.rank-badge.top3 {
  background: linear-gradient(135deg, #00bebd, #008c95);
  color: #fff;
}
.mc-title {
  font-size: 15.5px;
  font-weight: 600;
  color: var(--text-main);
  line-height: 1.35;
}
.mc-company {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 3px;
}
.score-pill {
  min-width: 58px;
  padding: 5px 8px;
  border-radius: 10px;
  text-align: center;
  flex-shrink: 0;
}
.score-pill.high {
  background: #e6f9f8;
  color: #008a8a;
  border: 1px solid #a8e8e6;
}
.score-pill.mid {
  background: #eff6ff;
  color: #1d4ed8;
  border: 1px solid #bfdbfe;
}
.score-pill.low {
  background: #fffbeb;
  color: #b45309;
  border: 1px solid #fde68a;
}
.sp-num {
  font-size: 18px;
  font-weight: 800;
  line-height: 1.1;
}
.sp-lbl {
  font-size: 10.5px;
  margin-top: 2px;
}
.mc-mid {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}
.mc-skills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}
.sk-chip {
  font-size: 11.5px;
  padding: 2px 7px;
  border-radius: 4px;
}
.sk-chip.hit {
  background: #ecfdf5;
  color: #047857;
  border: 1px solid #a7f3d0;
}
.sk-chip.miss {
  background: #fef2f2;
  color: #b91c1c;
  border: 1px solid #fecaca;
}
.mc-summary {
  margin-top: 10px;
  font-size: 12.5px;
  color: var(--text-secondary);
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.mc-foot {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid #f1f4f7;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.mc-sub {
  font-size: 11.5px;
  color: var(--text-muted);
}
.detail-col {
  position: sticky;
  top: 72px;
}
.detail-card {
  padding: 22px 26px;
  max-height: calc(100vh - 96px);
  overflow-y: auto;
}
.dc-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
}
.dc-badges {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 6px;
}
.dc-title {
  margin: 0;
  font-size: 21px;
  color: var(--text-main);
}
.dc-meta {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--text-secondary);
}
.ring-score {
  font-size: 19px;
  font-weight: 800;
  color: var(--text-main);
}
.ring-text {
  font-size: 11px;
  color: var(--text-muted);
}
.dc-actions {
  margin-top: 14px;
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}
.radar-section {
  display: grid;
  grid-template-columns: 270px 1fr;
  gap: 18px;
  align-items: center;
  margin-bottom: 18px;
}
.radar-box {
  height: 235px;
  width: 100%;
}
.dim-bars {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.dim-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.dim-label {
  display: flex;
  justify-content: space-between;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.dim-right small {
  color: var(--text-muted);
}
.skill-diff-box {
  background: #fafcfd;
  border: 1px solid var(--border-light);
  border-radius: 10px;
  padding: 14px 16px;
  margin-bottom: 18px;
}
.sd-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 10px;
}
.sd-row:last-child {
  margin-bottom: 0;
}
.sd-key {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
  white-space: nowrap;
  padding-top: 3px;
}
.sd-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.muted-none {
  font-size: 12.5px;
  color: var(--text-muted);
  padding-top: 3px;
}
.ok-none {
  font-size: 12.5px;
  color: #059669;
  font-weight: 600;
  padding-top: 3px;
}
.explain-box {
  border: 1px solid #d5efef;
  background: linear-gradient(180deg, #f4fcfc 0%, #ffffff 100%);
  border-radius: 10px;
  padding: 16px;
}
.eb-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 12px;
}
.eb-btns {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.rule-quote {
  font-size: 13px;
  line-height: 1.65;
  color: #374151;
  background: #fff;
  padding: 10px 12px;
  border-radius: 8px;
  border-left: 3px solid var(--brand-primary);
  margin-bottom: 12px;
}
.rq-tag {
  display: inline-block;
  font-size: 11px;
  font-weight: 600;
  color: var(--brand-primary-dark);
  background: var(--brand-primary-soft);
  padding: 1px 6px;
  border-radius: 4px;
  margin-right: 6px;
}
.ai-explain-body {
  font-size: 13.5px;
  line-height: 1.8;
  color: #1f2937;
  white-space: pre-wrap;
  background: #fff;
  padding: 14px 16px;
  border-radius: 8px;
  border: 1px solid #e5eff0;
}
.ai-explain-empty {
  font-size: 13px;
  color: var(--text-muted);
  text-align: center;
  padding: 18px 12px;
  background: rgba(255, 255, 255, 0.7);
  border-radius: 8px;
  border: 1px dashed #c8e5e5;
}
.jd-sub-title {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text-main);
  margin-bottom: 4px;
}
.jd-pre {
  margin: 0;
  white-space: pre-wrap;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.75;
  color: #4b5563;
}
.disliked-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  padding: 12px;
  border-radius: 8px;
  border: 1px solid var(--border-light);
  background: #fafbfc;
}
@media (max-width: 1024px) {
  .split-layout,
  .radar-section {
    grid-template-columns: 1fr;
  }
  .detail-col {
    position: static;
  }
  .detail-card {
    max-height: none;
    padding: 16px;
  }
}
@media (max-width: 640px) {
  .dc-head {
    flex-direction: column;
  }
  .wb-stat {
    margin-left: 0;
  }
  .rh-left :deep(.el-select),
  .rf-group :deep(.el-cascader) {
    width: 100% !important;
  }
}
</style>
