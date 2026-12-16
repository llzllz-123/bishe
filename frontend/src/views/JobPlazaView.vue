<template>
  <div class="plaza-wrap">
    <!-- 顶部全行业搜索与多维筛选区 -->
    <section class="search-hero">
      <div class="hero-inner">
        <div class="search-bar-row">
          <el-input
            v-model="filters.keyword"
            size="large"
            clearable
            placeholder="搜索全行业职位、技能或关键词，如 Java、财务会计、小红书运营、临床CRA、嵌入式..."
            class="hero-input"
            @keyup.enter="loadJobs(1)"
            @clear="loadJobs(1)"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" size="large" class="hero-search-btn" @click="loadJobs(1)">
            搜索职位
          </el-button>
          <el-button
            v-if="auth.role === 'STUDENT'"
            size="large"
            plain
            class="hero-cta-btn"
            @click="router.push('/recommendations')"
          >
            AI 智能推荐 Top-N
          </el-button>
          <el-button
            v-if="auth.role === 'STUDENT'"
            size="large"
            plain
            class="hero-cta-btn"
            @click="router.push('/resume-parse')"
          >
            上传简历 · 智能解析
          </el-button>
        </div>

        <div class="hot-row">
          <span class="hot-label">热门搜索：</span>
          <button
            v-for="kw in hotKeywords"
            :key="kw"
            type="button"
            class="hot-chip"
            @click="applyHot(kw)"
          >{{ kw }}</button>
        </div>

        <div v-if="!auth.isLoggedIn" class="demo-entry-strip">
          <span class="de-badge">快捷体验</span>
          <span class="de-desc">免注册一键切换三端角色体验完整 AI 匹配流程：</span>
          <el-button size="small" type="primary" plain @click="quickDemoLogin('student1', '/recommendations')">
            求职学生 (student1)
          </el-button>
          <el-button size="small" type="success" plain @click="quickDemoLogin('hr_gz', '/hr-applications')">
            企业 HR (hr_gz)
          </el-button>
          <el-button size="small" type="warning" plain @click="quickDemoLogin('admin', '/admin')">
            管理员 (admin)
          </el-button>
        </div>

        <div class="filter-panel">
          <div class="filter-line">
            <span class="f-key">行业大类</span>
            <button
              type="button"
              class="f-opt"
              :class="{ active: filters.categoryGroup === '全部' }"
              @click="selectCategoryGroup('全部')"
            >全行业 ({{ totalCatalogJobs }})</button>
            <button
              v-for="g in visibleCategories"
              :key="g.id"
              type="button"
              class="f-opt"
              :class="{ active: filters.categoryGroup === g.name }"
              @click="selectCategoryGroup(g.name)"
            >{{ g.name }}<small class="cnt-sup" v-if="g.jobCount">({{ g.jobCount }})</small></button>
            <el-button
              v-if="categoryTree.length > 6"
              link
              type="primary"
              size="small"
              @click="expandCategories = !expandCategories"
            >
              {{ expandCategories ? '收起行业 ▲' : `展开全部 ${categoryTree.length} 个行业 ▼` }}
            </el-button>
          </div>

          <div class="filter-line sub-cat-line" v-if="activeSubCategories.length">
            <span class="f-key">细分职能</span>
            <button
              type="button"
              class="f-opt"
              :class="{ active: filters.category === '全部' }"
              @click="selectFilter('category', '全部')"
            >全部职能</button>
            <button
              v-for="sub in activeSubCategories"
              :key="sub.id"
              type="button"
              class="f-opt"
              :class="{ active: filters.category === sub.name }"
              @click="selectFilter('category', sub.name)"
            >{{ sub.name }}<small class="cnt-sup" v-if="sub.jobCount">({{ sub.jobCount }})</small></button>
          </div>

          <div class="filter-line">
            <span class="f-key">工作城市</span>
            <button
              v-for="c in cities"
              :key="c"
              type="button"
              class="f-opt"
              :class="{ active: filters.city === c }"
              @click="selectFilter('city', c)"
            >{{ c }}</button>
          </div>

          <div class="filter-line">
            <span class="f-key">求职类型</span>
            <button
              v-for="t in jobTypes"
              :key="t.value"
              type="button"
              class="f-opt"
              :class="{ active: filters.jobType === t.value }"
              @click="selectFilter('jobType', t.value)"
            >{{ t.label }}</button>

            <span class="f-key f-key-inline">最低月薪</span>
            <button
              v-for="s in salaryOptions"
              :key="s.value"
              type="button"
              class="f-opt"
              :class="{ active: filters.salaryMin === s.value }"
              @click="selectFilter('salaryMin', s.value)"
            >{{ s.label }}</button>
          </div>

          <div class="filter-line">
            <span class="f-key">学历门槛</span>
            <button
              v-for="d in degreeOptions"
              :key="d.value"
              type="button"
              class="f-opt"
              :class="{ active: filters.degreeLevel === d.value }"
              @click="selectFilter('degreeLevel', d.value)"
            >{{ d.label }}</button>

            <span class="f-key f-key-inline">岗位来源</span>
            <button
              v-for="src in sourceOptions"
              :key="src.value"
              type="button"
              class="f-opt"
              :class="{ active: filters.sourcePlatform === src.value }"
              @click="selectFilter('sourcePlatform', src.value)"
            >{{ src.label }}</button>
          </div>
        </div>
      </div>
    </section>

    <!-- 主体：左列表 + 右详情分栏 -->
    <div class="page-container">
      <div class="result-bar">
        <div class="result-left">
          <span>共找到 <strong>{{ total }}</strong> 个优质在招岗位</span>
          <div v-if="activeFilterChips.length" class="active-chips">
            <el-tag
              v-for="chip in activeFilterChips"
              :key="chip.key"
              size="small"
              closable
              type="info"
              @close="clearSingleFilter(chip.key)"
            >{{ chip.label }}</el-tag>
            <el-button link type="primary" size="small" @click="resetFilters">清空筛选</el-button>
          </div>
        </div>
        <span class="hint-text">点击左侧职位卡片即时查看岗位要求与技能拆解</span>
      </div>

      <el-skeleton v-if="loading" :rows="8" animated />

      <el-empty v-else-if="jobs.length === 0" description="暂无符合条件的岗位，试试放宽筛选条件">
        <el-button type="primary" @click="resetFilters">重置筛选</el-button>
      </el-empty>

      <div v-else class="split-layout">
        <!-- 左侧岗位卡片列表 -->
        <div class="job-list-col">
          <div
            v-for="item in jobs"
            :key="item.job.id"
            class="job-card boss-card"
            :class="{ selected: activeJob?.job.id === item.job.id }"
            tabindex="0"
            role="button"
            @click="selectJob(item)"
            @keyup.enter="selectJob(item)"
          >
            <div class="jc-head">
              <div class="jc-title">{{ item.job.title }}</div>
              <div class="salary-text jc-salary">
                {{ item.job.salaryMin }}-{{ item.job.salaryMax }}K
                <span v-if="item.job.salaryMonths > 12" class="months">·{{ item.job.salaryMonths }}薪</span>
              </div>
            </div>

            <div class="jc-meta">
              <span class="tag-pill">{{ item.job.city }}{{ item.job.district ? '·' + item.job.district : '' }}</span>
              <span class="tag-pill">{{ item.job.expLabel }}</span>
              <span class="tag-pill">{{ item.job.degreeName }}</span>
              <span class="tag-pill teal">{{ jobTypeText(item.job.jobType) }}</span>
              <span v-if="item.job.sourcePlatform && item.job.sourcePlatform !== 'LOCAL'" class="tag-pill live-src">
                联网·{{ item.job.sourcePlatform }}
              </span>
            </div>

            <div class="jc-skills">
              <span
                v-for="sk in (item.requiredSkills || []).slice(0, 5)"
                :key="sk.id"
                class="skill-mini"
              >{{ sk.normalizedName }}</span>
            </div>

            <div class="jc-foot">
              <div class="company-brief">
                <span class="co-avatar">{{ (item.company?.shortName || '企').slice(0, 1) }}</span>
                <div style="min-width: 0">
                  <div class="co-name">{{ item.company?.name || '合作企业' }}</div>
                  <div class="co-sub">{{ item.company?.industry }} · {{ item.company?.companySize }}</div>
                </div>
              </div>
              <div class="hr-brief">{{ item.hrName }} · {{ item.hrTitle }}</div>
            </div>
          </div>

          <div class="pager-wrap">
            <el-pagination
              background
              layout="prev, pager, next"
              :total="total"
              :page-size="filters.size"
              :current-page="filters.page"
              @current-change="loadJobs"
            />
          </div>
        </div>

        <!-- 右侧粘性职位详情面板 -->
        <div class="job-detail-col" v-if="activeJob">
          <div class="detail-card boss-card">
            <div class="detail-header">
              <div style="min-width: 0">
                <div class="detail-badges">
                  <span class="tag-pill teal">{{ jobTypeText(activeJob.job.jobType) }}</span>
                  <span class="tag-pill" v-if="activeJob.job.categoryGroup">{{ activeJob.job.categoryGroup }}</span>
                  <span class="tag-pill">{{ activeJob.job.category }}</span>
                  <span v-if="activeJob.job.sourcePlatform && activeJob.job.sourcePlatform !== 'LOCAL'" class="tag-pill live-src">
                    联网实时 · {{ activeJob.job.sourcePlatform }}
                  </span>
                </div>
                <h2 class="detail-title">{{ activeJob.job.title }}</h2>
                <div class="detail-meta-row">
                  <span><el-icon><Location /></el-icon> {{ activeJob.job.city }} {{ activeJob.job.district }}</span>
                  <span><el-icon><Briefcase /></el-icon> {{ activeJob.job.expLabel }}</span>
                  <span><el-icon><School /></el-icon> {{ activeJob.job.degreeName }}及以上</span>
                </div>
              </div>
              <div class="detail-salary-box">
                <div class="salary-text big-salary">
                  {{ activeJob.job.salaryMin }}-{{ activeJob.job.salaryMax }}K
                </div>
                <div class="salary-sub">{{ activeJob.job.salaryMonths }}薪制</div>
              </div>
            </div>

            <div class="detail-actions">
              <!-- 企业直招岗位支持站内一键投递；外部联网同步岗位引导前往原平台投递 -->
              <template v-if="isExternalJob(activeJob)">
                <el-button
                  v-if="activeJob.job.sourceUrl"
                  type="primary"
                  tag="a"
                  :href="activeJob.job.sourceUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  前往原平台投递 ↗
                </el-button>
              </template>
              <el-button
                v-else-if="auth.role === 'STUDENT'"
                :type="activeJob.applied ? 'success' : 'primary'"
                :disabled="activeJob.applied"
                :loading="applying"
                @click="startApply(activeJob)"
              >
                {{ activeJob.applied ? '✓ 已投递简历' : '一键投递简历' }}
              </el-button>

              <el-button
                v-if="auth.role === 'STUDENT'"
                :type="activeJob.favorited ? 'warning' : 'default'"
                @click="toggleFavorite(activeJob)"
              >
                <el-icon><Star /></el-icon>
                {{ activeJob.favorited ? '已收藏' : '收藏职位' }}
              </el-button>
              <el-button
                v-if="auth.role === 'STUDENT' || auth.role === 'ADMIN'"
                plain
                type="primary"
                @click="router.push({ path: '/resume-advice', query: { jobId: activeJob.job.id } })"
              >
                AI 匹配分析 &amp; STAR 简历优化
              </el-button>
              <el-button
                v-if="auth.role === 'STUDENT'"
                plain
                @click="router.push('/recommendations')"
              >
                查看我的智能推荐
              </el-button>
              <el-button
                v-if="!auth.isLoggedIn"
                type="primary"
                @click="router.push('/login')"
              >
                登录开启 AI 简历解析与匹配
              </el-button>
              <el-link
                v-if="!isExternalJob(activeJob) && activeJob.job.sourceUrl"
                :href="activeJob.job.sourceUrl"
                target="_blank"
                type="primary"
                style="margin-left: auto; font-size: 13px"
              >查看原始招聘来源 ↗</el-link>
            </div>

            <div class="welfare-strip" v-if="activeJob.welfareTags?.length">
              <span v-for="w in activeJob.welfareTags" :key="w" class="tag-pill orange">{{ w }}</span>
            </div>

            <el-divider />

            <div class="detail-block">
              <h3 class="section-title">技能要求画像（已对齐标准技能词典）</h3>
              <div class="skill-group" v-if="activeJob.requiredSkills?.length">
                <span class="sg-label">必需技能：</span>
                <el-tag
                  v-for="s in activeJob.requiredSkills"
                  :key="s.id"
                  type="success"
                  effect="light"
                  class="mr-tag"
                >{{ s.normalizedName }}</el-tag>
              </div>
              <div class="skill-group" v-if="activeJob.preferredSkills?.length">
                <span class="sg-label">加分技能：</span>
                <el-tag
                  v-for="s in activeJob.preferredSkills"
                  :key="s.id"
                  type="warning"
                  effect="plain"
                  class="mr-tag"
                >{{ s.normalizedName }}</el-tag>
              </div>
            </div>

            <div class="detail-block">
              <h3 class="section-title">岗位职责</h3>
              <pre class="jd-pre">{{ activeJob.job.description }}</pre>
            </div>

            <div class="detail-block">
              <h3 class="section-title">任职要求</h3>
              <pre class="jd-pre">{{ activeJob.job.requirements }}</pre>
            </div>

            <div class="company-box" v-if="activeJob.company">
              <div class="cb-head">
                <span class="co-avatar lg">{{ (activeJob.company.shortName || '企').slice(0, 1) }}</span>
                <div>
                  <div class="cb-name">{{ activeJob.company.name }}</div>
                  <div class="cb-meta">
                    {{ activeJob.company.industry }} · {{ activeJob.company.companyType }} · {{ activeJob.company.companySize }}
                  </div>
                </div>
              </div>
              <p class="cb-desc">{{ activeJob.company.description }}</p>
              <div class="cb-addr">工作地点：{{ activeJob.job.address || activeJob.company.address }}</div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 多简历投递选择弹窗 -->
    <el-dialog v-model="applyDialogVisible" title="选择要投递的简历" width="min(460px, 92vw)">
      <p style="margin: 0 0 12px; font-size: 13.5px; color: var(--text-secondary)">
        目标岗位：<strong>{{ pendingApplyJob?.job?.title }}</strong>
      </p>
      <el-radio-group v-model="selectedApplyResumeId" style="display: flex; flex-direction: column; gap: 10px; align-items: stretch">
        <el-radio
          v-for="r in myResumes"
          :key="r.id"
          :value="r.id"
          border
          style="margin-right: 0; height: auto; padding: 10px 14px"
        >
          <div>
            <strong>{{ r.title }}</strong>
            <el-tag v-if="r.isDefault" size="small" type="success" style="margin-left: 6px">默认</el-tag>
            <div style="font-size: 12px; color: var(--text-muted); margin-top: 2px">
              {{ r.expectedPosition || '未填期望岗位' }} · 完整度 {{ r.completenessScore || 0 }}%
            </div>
          </div>
        </el-radio>
      </el-radio-group>
      <template #footer>
        <el-button @click="applyDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="applying" @click="confirmApplyWithResume">确认投递</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import http from '../api/request'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const hotKeywords = ['Java', 'Spring AI', '财务会计', '小红书运营', '跨境电商', 'HRBP', '嵌入式', '临床CRA', '法务合规', '数据分析']
const cities = ['全部', '广州', '深圳', '北京', '上海', '杭州', '成都', '武汉', '南京', '苏州', '远程']
const jobTypes = [
  { label: '全部', value: 'ALL' },
  { label: '校园招聘', value: 'CAMPUS' },
  { label: '实习岗位', value: 'INTERN' },
  { label: '社会招聘', value: 'FULLTIME' }
]
const salaryOptions = [
  { label: '不限', value: 0 },
  { label: '8K+', value: 8 },
  { label: '12K+', value: 12 },
  { label: '18K+', value: 18 },
  { label: '25K+', value: 25 }
]
const degreeOptions = [
  { label: '不限学历', value: 0 },
  { label: '大专及以下可投', value: 1 },
  { label: '本科及以下可投', value: 2 },
  { label: '硕士及以下可投', value: 3 }
]
const sourceOptions = [
  { label: '全部来源', value: 'ALL' },
  { label: '企业直招', value: 'LOCAL' },
  { label: '联网实时', value: 'ONLINE' },
  { label: 'V2EX', value: 'V2EX' },
  { label: 'Remotive', value: 'REMOTIVE' },
  { label: 'Jobicy', value: 'JOBICY' }
]

const categoryTree = ref([])
const totalCatalogJobs = ref(0)
const expandCategories = ref(false)

const filters = reactive({
  keyword: '',
  city: '全部',
  jobType: 'ALL',
  categoryGroup: '全部',
  category: '全部',
  sourcePlatform: 'ALL',
  salaryMin: 0,
  degreeLevel: 0,
  page: 1,
  size: 12
})

const visibleCategories = computed(() => {
  if (expandCategories.value || categoryTree.value.length <= 6) {
    return categoryTree.value
  }
  const idx = categoryTree.value.findIndex((g) => g.name === filters.categoryGroup)
  if (idx >= 6) return categoryTree.value
  return categoryTree.value.slice(0, 6)
})

const activeSubCategories = computed(() => {
  if (filters.categoryGroup === '全部') return []
  const hit = categoryTree.value.find((g) => g.name === filters.categoryGroup)
  return hit?.children || []
})

const activeFilterChips = computed(() => {
  const chips = []
  if (filters.keyword) chips.push({ key: 'keyword', label: `关键词：${filters.keyword}` })
  if (filters.categoryGroup !== '全部') chips.push({ key: 'categoryGroup', label: `行业：${filters.categoryGroup}` })
  if (filters.category !== '全部') chips.push({ key: 'category', label: `职能：${filters.category}` })
  if (filters.city !== '全部') chips.push({ key: 'city', label: `城市：${filters.city}` })
  if (filters.jobType !== 'ALL') chips.push({ key: 'jobType', label: `类型：${jobTypeText(filters.jobType)}` })
  if (filters.salaryMin > 0) chips.push({ key: 'salaryMin', label: `月薪：${filters.salaryMin}K+` })
  if (filters.degreeLevel > 0) {
    const d = degreeOptions.find((x) => x.value === filters.degreeLevel)
    chips.push({ key: 'degreeLevel', label: d ? d.label : '' })
  }
  if (filters.sourcePlatform !== 'ALL') chips.push({ key: 'sourcePlatform', label: `来源：${filters.sourcePlatform}` })
  return chips
})

const loading = ref(false)
const applying = ref(false)
const jobs = ref([])
const total = ref(0)
const activeJob = ref(null)
const viewedJobIds = new Set()

const myResumes = ref([])
const applyDialogVisible = ref(false)
const pendingApplyJob = ref(null)
const selectedApplyResumeId = ref(null)

function jobTypeText(t) {
  if (t === 'CAMPUS') return '校招'
  if (t === 'INTERN') return '实习'
  return '社招'
}

function isExternalJob(item) {
  return item?.job?.sourcePlatform && item.job.sourcePlatform !== 'LOCAL'
}

async function loadCategories() {
  const data = await http.get('/categories/tree')
  categoryTree.value = data.tree || []
  totalCatalogJobs.value = data.totalPublishedJobs || 0
}

function selectCategoryGroup(groupName) {
  filters.categoryGroup = groupName
  filters.category = '全部'
  loadJobs(1)
}

function syncQueryToUrl() {
  const q = {}
  if (filters.keyword) q.keyword = filters.keyword
  if (filters.city !== '全部') q.city = filters.city
  if (filters.jobType !== 'ALL') q.jobType = filters.jobType
  if (filters.categoryGroup !== '全部') q.categoryGroup = filters.categoryGroup
  if (filters.category !== '全部') q.category = filters.category
  if (filters.sourcePlatform !== 'ALL') q.sourcePlatform = filters.sourcePlatform
  if (filters.salaryMin > 0) q.salaryMin = String(filters.salaryMin)
  if (filters.degreeLevel > 0) q.degreeLevel = String(filters.degreeLevel)
  if (filters.page > 1) q.page = String(filters.page)
  router.replace({ query: q }).catch(() => {})
}

function restoreFiltersFromUrl() {
  const q = route.query
  if (q.keyword) filters.keyword = String(q.keyword)
  if (q.city) filters.city = String(q.city)
  if (q.jobType) filters.jobType = String(q.jobType)
  if (q.categoryGroup) filters.categoryGroup = String(q.categoryGroup)
  if (q.category) filters.category = String(q.category)
  if (q.sourcePlatform) filters.sourcePlatform = String(q.sourcePlatform)
  if (q.salaryMin) filters.salaryMin = Number(q.salaryMin) || 0
  if (q.degreeLevel) filters.degreeLevel = Number(q.degreeLevel) || 0
  if (q.page) filters.page = Math.max(1, Number(q.page) || 1)
}

async function loadJobs(page = 1) {
  filters.page = page
  syncQueryToUrl()
  loading.value = true
  try {
    const params = { ...filters }
    if (!params.salaryMin) delete params.salaryMin
    if (!params.degreeLevel) delete params.degreeLevel
    const data = await http.get('/jobs', { params })
    jobs.value = data.records || []
    total.value = data.total || 0
    activeJob.value = jobs.value.length > 0 ? jobs.value[0] : null
  } finally {
    loading.value = false
  }
}

async function selectJob(item) {
  activeJob.value = item
  const jid = item?.job?.id
  if (jid && !viewedJobIds.has(jid)) {
    viewedJobIds.add(jid)
    try {
      const fresh = await http.get(`/jobs/${jid}`, { silentError: true })
      if (fresh && activeJob.value?.job?.id === jid) {
        activeJob.value = fresh
      }
    } catch {
      // Non-fatal; keep list detail
    }
  }
}

function applyHot(kw) {
  filters.keyword = kw
  loadJobs(1)
}

async function quickDemoLogin(username, targetPath) {
  await auth.login({ username, password: '123456' })
  ElMessage.success(`已切换为体验账号：${username}`)
  router.push(targetPath || '/')
}

function selectFilter(field, val) {
  filters[field] = val
  loadJobs(1)
}

function clearSingleFilter(key) {
  if (key === 'keyword') filters.keyword = ''
  else if (key === 'categoryGroup') {
    filters.categoryGroup = '全部'
    filters.category = '全部'
  } else if (key === 'category') filters.category = '全部'
  else if (key === 'city') filters.city = '全部'
  else if (key === 'jobType') filters.jobType = 'ALL'
  else if (key === 'salaryMin') filters.salaryMin = 0
  else if (key === 'degreeLevel') filters.degreeLevel = 0
  else if (key === 'sourcePlatform') filters.sourcePlatform = 'ALL'
  loadJobs(1)
}

function resetFilters() {
  filters.keyword = ''
  filters.city = '全部'
  filters.jobType = 'ALL'
  filters.categoryGroup = '全部'
  filters.category = '全部'
  filters.sourcePlatform = 'ALL'
  filters.salaryMin = 0
  filters.degreeLevel = 0
  loadJobs(1)
}

async function toggleFavorite(item) {
  const res = await http.post(`/jobs/${item.job.id}/behavior`, { action: 'FAVORITE' })
  item.favorited = res.active
  ElMessage.success(res.active ? '已收藏该岗位' : '已取消收藏')
}

async function startApply(item) {
  if (myResumes.value.length === 0) {
    try {
      myResumes.value = (await http.get('/resumes/mine', { silentError: true })) || []
    } catch {
      myResumes.value = []
    }
  }
  if (myResumes.value.length > 1) {
    pendingApplyJob.value = item
    const def = myResumes.value.find((r) => r.isDefault) || myResumes.value[0]
    selectedApplyResumeId.value = def?.id || null
    applyDialogVisible.value = true
    return
  }
  await applyJob(item, myResumes.value[0]?.id || null)
}

async function confirmApplyWithResume() {
  if (!pendingApplyJob.value) return
  await applyJob(pendingApplyJob.value, selectedApplyResumeId.value)
  applyDialogVisible.value = false
}

async function applyJob(item, resumeId = null) {
  applying.value = true
  try {
    const payload = { jobId: item.job.id }
    if (resumeId) payload.resumeId = resumeId
    const res = await http.post('/applications', payload)
    item.applied = true
    const idx = jobs.value.findIndex((x) => x.job.id === item.job.id)
    if (idx >= 0) jobs.value[idx].applied = true
    ElMessage.success(`投递成功！匹配快照 ${Number(res.matchScoreSnapshot || 0).toFixed(1)} 分，可在「投递与收藏」查看进度`)
  } finally {
    applying.value = false
  }
}

onMounted(async () => {
  restoreFiltersFromUrl()
  await Promise.all([loadCategories(), loadJobs(filters.page)])
})
</script>

<style scoped>
.search-hero {
  background: linear-gradient(180deg, #dff7f6 0%, #f4f6f9 100%);
  border-bottom: 1px solid var(--border-light);
  padding: 20px 0 16px;
}
.hero-inner {
  max-width: 1280px;
  margin: 0 auto;
  padding: 0 24px;
}
.search-bar-row {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
}
.hero-input {
  flex: 1;
  min-width: 240px;
}
.hero-input :deep(.el-input__wrapper) {
  border-radius: 10px;
  box-shadow: 0 2px 12px rgba(0, 190, 189, 0.12);
}
.hero-search-btn {
  border-radius: 10px;
  padding: 0 24px;
  font-weight: 600;
}
.hero-cta-btn {
  border-radius: 10px;
  border-color: var(--brand-primary);
  color: var(--brand-primary-dark);
  font-weight: 600;
}
.hot-row {
  margin-top: 12px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
}
.demo-entry-strip {
  margin-top: 10px;
  padding: 8px 14px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  border: 1px solid #ccebeb;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
}
.de-badge {
  background: #00bebd;
  color: #fff;
  padding: 2px 8px;
  border-radius: 6px;
  font-weight: 600;
  font-size: 12px;
}
.de-desc {
  color: var(--text-secondary);
}
.hot-label {
  color: var(--text-muted);
}
.hot-chip {
  padding: 3px 10px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.88);
  color: var(--text-secondary);
  cursor: pointer;
  border: 1px solid #e1ecec;
  font-size: 12.5px;
  transition: all 0.15s;
}
.hot-chip:hover {
  border-color: var(--brand-primary);
  color: var(--brand-primary-dark);
}
.filter-panel {
  margin-top: 14px;
  background: #fff;
  border-radius: 12px;
  padding: 12px 16px;
  border: 1px solid var(--border-light);
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.filter-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 13px;
}
.f-key {
  width: 68px;
  color: var(--text-muted);
  font-weight: 500;
  flex-shrink: 0;
}
.f-key-inline {
  margin-left: 12px;
}
.f-opt {
  padding: 4px 10px;
  border-radius: 6px;
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--text-secondary);
  font-size: 13px;
  transition: all 0.15s;
}
.f-opt:hover {
  color: var(--brand-primary-dark);
  background: #f5fbfb;
}
.f-opt.active {
  background: var(--brand-primary-soft);
  color: var(--brand-primary-dark);
  font-weight: 600;
}
.sub-cat-line {
  background: #f7fcfc;
  padding: 6px 10px;
  border-radius: 8px;
  border: 1px dashed #cdeaea;
}
.cnt-sup {
  margin-left: 2px;
  font-size: 11px;
  opacity: 0.72;
}
.tag-pill.live-src {
  background: #eef2ff;
  color: #4338ca;
  font-weight: 500;
}
.result-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
  font-size: 13.5px;
  color: var(--text-secondary);
}
.result-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.active-chips {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.hint-text {
  color: var(--text-muted);
  font-size: 12.5px;
}
.split-layout {
  display: grid;
  grid-template-columns: 440px 1fr;
  gap: 18px;
  align-items: start;
}
.job-list-col {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}
.job-card {
  padding: 16px 18px;
  cursor: pointer;
  border: 1.5px solid transparent;
}
.job-card.selected {
  border-color: var(--brand-primary);
  box-shadow: 0 6px 20px rgba(0, 190, 189, 0.15);
}
.jc-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
}
.jc-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main);
  line-height: 1.35;
  word-break: break-word;
}
.jc-salary {
  font-size: 17px;
  white-space: nowrap;
}
.months {
  font-size: 12px;
  font-weight: 500;
}
.jc-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}
.jc-skills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}
.skill-mini {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 4px;
  background: #f0f9f9;
  color: #007d7d;
  border: 1px solid #d5f0ef;
}
.jc-foot {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid #f1f4f7;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.company-brief {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.co-avatar {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: linear-gradient(135deg, #00bebd, #008c95);
  color: #fff;
  font-weight: 700;
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.co-avatar.lg {
  width: 44px;
  height: 44px;
  font-size: 18px;
}
.co-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-main);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.co-sub {
  font-size: 11.5px;
  color: var(--text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hr-brief {
  font-size: 12px;
  color: var(--text-muted);
  white-space: nowrap;
  flex-shrink: 0;
}
.pager-wrap {
  display: flex;
  justify-content: center;
  margin-top: 8px;
}
.job-detail-col {
  position: sticky;
  top: 72px;
  min-width: 0;
}
.detail-card {
  padding: 24px 28px;
  max-height: calc(100vh - 96px);
  overflow-y: auto;
}
.detail-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
}
.detail-badges {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}
.detail-title {
  margin: 0;
  font-size: 22px;
  color: var(--text-main);
  word-break: break-word;
}
.detail-meta-row {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 10px;
  font-size: 13.5px;
  color: var(--text-secondary);
}
.detail-meta-row span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.detail-salary-box {
  text-align: right;
  flex-shrink: 0;
  white-space: nowrap;
}
.big-salary {
  font-size: 26px;
  white-space: nowrap;
}
.salary-sub {
  font-size: 12px;
  color: var(--text-muted);
}
.detail-actions {
  margin-top: 16px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.welfare-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 14px;
}
.detail-block {
  margin-bottom: 20px;
}
.skill-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}
.sg-label {
  font-size: 13px;
  color: var(--text-secondary);
  font-weight: 600;
}
.mr-tag {
  margin: 0;
}
.jd-pre {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: 14px;
  line-height: 1.8;
  color: #374151;
}
.company-box {
  background: #f8fafc;
  border-radius: 10px;
  padding: 16px;
  border: 1px solid var(--border-light);
}
.cb-head {
  display: flex;
  align-items: center;
  gap: 12px;
}
.cb-name {
  font-size: 15px;
  font-weight: 600;
}
.cb-meta {
  font-size: 12.5px;
  color: var(--text-muted);
  margin-top: 2px;
}
.cb-desc {
  font-size: 13px;
  color: var(--text-secondary);
  line-height: 1.65;
  margin: 10px 0 8px;
}
.cb-addr {
  font-size: 12.5px;
  color: var(--text-muted);
}
@media (max-width: 980px) {
  .split-layout {
    grid-template-columns: 1fr;
  }
  .job-detail-col {
    position: static;
  }
  .detail-card {
    max-height: none;
    padding: 18px 16px;
  }
}
@media (max-width: 640px) {
  .hero-inner {
    padding: 0 12px;
  }
  .f-key-inline {
    margin-left: 0;
  }
  .detail-header {
    flex-direction: column;
    gap: 8px;
  }
  .detail-salary-box {
    text-align: left;
  }
  .detail-title {
    font-size: 18px;
  }
  .big-salary {
    font-size: 22px;
  }
}
</style>
