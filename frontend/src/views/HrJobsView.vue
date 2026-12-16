<template>
  <div class="page-container">
    <div class="hr-head boss-card">
      <div>
        <h2 style="margin: 0 0 4px">企业 HR 岗位管理工作台</h2>
        <p style="margin: 0; font-size: 13px; color: var(--text-muted)">
          结构化维护岗位薪资区间、必需技能与加分技能，系统将自动对齐标准技能库并接入推荐池。
        </p>
      </div>
      <el-button type="primary" size="large" @click="openDrawer(null)">+ 发布新岗位</el-button>
    </div>

    <div class="boss-card" style="padding: 18px">
      <div class="status-filter-row">
        <el-radio-group v-model="statusFilter" size="small">
          <el-radio-button value="ALL">全部 ({{ jobs.length }})</el-radio-button>
          <el-radio-button value="PUBLISHED">已上架 ({{ countByStatus('PUBLISHED') }})</el-radio-button>
          <el-radio-button value="PENDING_REVIEW">待审核 ({{ countByStatus('PENDING_REVIEW') }})</el-radio-button>
          <el-radio-button value="REJECTED">已驳回 ({{ countByStatus('REJECTED') }})</el-radio-button>
          <el-radio-button value="OFFLINE">已下架 ({{ countByStatus('OFFLINE') }})</el-radio-button>
        </el-radio-group>
      </div>

      <div class="table-scroll-wrap">
      <el-table :data="filteredJobs" v-loading="loading" stripe>
        <el-table-column label="岗位名称" min-width="220">
          <template #default="{ row }">
            <div style="font-weight: 600">{{ row.job.title }}</div>
            <div style="font-size: 12px; color: var(--text-muted)">
              {{ row.job.city }}{{ row.job.district ? '·' + row.job.district : '' }} · {{ row.job.category }} · {{ row.job.expLabel }} · {{ row.job.degreeName }}
            </div>
            <div v-if="row.job.status === 'REJECTED' && row.job.rejectReason" class="reject-reason-tip">
              驳回原因：{{ row.job.rejectReason }}
            </div>
          </template>
        </el-table-column>
        <el-table-column label="薪资" width="130">
          <template #default="{ row }">
            <span class="salary-text">{{ row.job.salaryMin }}-{{ row.job.salaryMax }}K</span>
          </template>
        </el-table-column>
        <el-table-column label="必需技能" min-width="220">
          <template #default="{ row }">
            <el-tag
              v-for="s in (row.requiredSkills || []).slice(0, 5)"
              :key="s.id"
              size="small"
              type="success"
              style="margin: 2px"
            >{{ s.normalizedName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="statusType(row.job.status)" size="small">{{ statusLabel(row.job.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="浏览/投递" width="100">
          <template #default="{ row }">{{ row.job.viewCount }} / {{ row.job.applyCount }}</template>
        </el-table-column>
        <el-table-column label="操作" width="260" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              @click="router.push({ path: '/hr-candidates', query: { jobId: row.job.id } })"
            >匹配候选人</el-button>
            <el-button
              v-if="row.job.status === 'REJECTED'"
              link
              type="warning"
              @click="openDrawer(row)"
            >修改并重新提审</el-button>
            <el-button v-else link type="primary" @click="openDrawer(row)">编辑</el-button>
            <el-button
              v-if="row.job.status === 'PUBLISHED'"
              link
              type="warning"
              @click="confirmOffline(row)"
            >下架</el-button>
            <el-button
              v-if="row.job.status === 'OFFLINE'"
              link
              type="success"
              @click="changeStatus(row.job.id, 'PUBLISHED')"
            >重新上架</el-button>
          </template>
        </el-table-column>
      </el-table>
      </div>
    </div>

    <!-- 发布/编辑抽屉 -->
    <el-drawer v-model="drawerVisible" :title="editingId ? '编辑岗位' : '发布新岗位'" size="min(640px, 94vw)">
      <!-- 一键粘贴 JD AI 解析回填卡片 -->
      <div class="jd-parse-box">
        <div class="jp-head">
          <div>
            <span class="jp-title">粘贴原始 JD 一键 AI 结构化回填</span>
            <span class="jp-sub">自动识别薪资、学历、职责与必需/加分技能并归一化</span>
          </div>
          <el-button link type="primary" size="small" @click="fillSampleJd">填入示例 JD</el-button>
        </div>
        <el-input
          v-model="rawJdText"
          type="textarea"
          :rows="4"
          placeholder="直接粘贴招聘网站或文档里的完整岗位 JD，点击下方按钮自动拆解并填充表单..."
        />
        <div class="jp-actions">
          <div class="jp-meta">
            <el-tag v-if="jdParseMeta.modelUsed" :type="jdParseMeta.degraded ? 'warning' : 'success'" size="small">
              {{ jdParseMeta.degraded ? '降级模式：' : 'AI 模型：' }}{{ jdParseMeta.modelUsed }}
            </el-tag>
          </div>
          <el-button type="primary" plain size="small" :loading="parsingJd" @click="parseRawJd">
            一键 AI 解析并回填表单
          </el-button>
        </div>
      </div>

      <el-form :model="form" label-position="top">
        <el-form-item label="岗位名称" required>
          <el-input v-model="form.title" placeholder="例如：Java后端开发工程师（校招）" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="全行业职能分类（大类 / 细分职能）">
              <el-cascader
                v-model="categoryPath"
                :options="categoryTree"
                :props="{ value: 'name', label: 'name', children: 'children' }"
                filterable
                style="width: 100%"
                placeholder="选择行业大类与细分职能"
                @change="onCategoryChange"
              />
            </el-form-item>
          </el-col>
          <el-col :span="6">
            <el-form-item label="求职类型">
              <el-select v-model="form.jobType" style="width: 100%">
                <el-option value="CAMPUS" label="校招" />
                <el-option value="INTERN" label="实习" />
                <el-option value="FULLTIME" label="社招" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="6">
            <el-form-item label="工作城市" required>
              <el-input v-model="form.city" placeholder="广州" />
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="最低月薪(K)">
              <el-input-number v-model="form.salaryMin" :min="1" :max="100" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="最高月薪(K)">
              <el-input-number v-model="form.salaryMax" :min="1" :max="150" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="年薪月数">
              <el-input-number v-model="form.salaryMonths" :min="12" :max="24" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="最低学历">
              <el-select v-model="form.degreeLevel" style="width: 100%">
                <el-option :value="1" label="大专" />
                <el-option :value="2" label="本科" />
                <el-option :value="3" label="硕士" />
                <el-option :value="4" label="博士" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="最少经验(年)">
              <el-input-number v-model="form.expMinYears" :min="0" :max="20" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="最多经验(年)">
              <el-input-number v-model="form.expMaxYears" :min="0" :max="25" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="12" :sm="8">
            <el-form-item label="所在区域">
              <el-input v-model="form.district" placeholder="如：天河区" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="16">
            <el-form-item label="详细办公地址">
              <el-input v-model="form.address" placeholder="如：科韵路软件园 A 座 12 楼" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="必需技能（逗号分隔，自动归一化，留空将从JD自动提取）">
          <el-input v-model="requiredSkillsText" placeholder="Java, Spring Boot, MySQL, Redis" />
        </el-form-item>
        <el-form-item label="加分技能（逗号分隔）">
          <el-input v-model="preferredSkillsText" placeholder="Spring AI, Docker, RabbitMQ" />
        </el-form-item>
        <el-form-item label="福利标签（逗号分隔）">
          <el-input v-model="welfareText" placeholder="14薪, 周末双休, 弹性打卡, 导师带教" />
        </el-form-item>
        <el-form-item label="岗位职责" required>
          <el-input v-model="form.description" type="textarea" :rows="4" />
        </el-form-item>
        <el-form-item label="任职要求" required>
          <el-input v-model="form.requirements" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="drawerVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveJob">提交保存</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../api/request'
import { formatJobStatus, jobStatusTagType } from '../constants/enums'

const router = useRouter()
const statusFilter = ref('ALL')
const categoryTree = ref([])
const categoryPath = ref(['互联网与IT技术', '后端开发'])
const loading = ref(false)
const saving = ref(false)
const parsingJd = ref(false)
const jobs = ref([])
const drawerVisible = ref(false)
const editingId = ref(null)
const requiredSkillsText = ref('')
const preferredSkillsText = ref('')
const welfareText = ref('')
const rawJdText = ref('')
const jdParseMeta = reactive({ modelUsed: '', degraded: false, semanticTags: [] })

const form = reactive({
  title: '',
  jobType: 'CAMPUS',
  categoryGroup: '互联网与IT技术',
  category: '后端开发',
  city: '广州',
  district: '',
  address: '',
  salaryMin: 12,
  salaryMax: 18,
  salaryMonths: 14,
  degreeLevel: 2,
  expMinYears: 0,
  expMaxYears: 2,
  expLabel: '应届生/校招',
  description: '',
  requirements: ''
})

const filteredJobs = computed(() => {
  if (statusFilter.value === 'ALL') return jobs.value
  return jobs.value.filter((x) => x.job.status === statusFilter.value)
})

function countByStatus(st) {
  return jobs.value.filter((x) => x.job.status === st).length
}

function statusLabel(st) {
  return formatJobStatus(st)
}
function statusType(st) {
  return jobStatusTagType(st)
}

function onCategoryChange(val) {
  if (val && val.length >= 2) {
    form.categoryGroup = val[0]
    form.category = val[1]
  }
}

async function loadJobs() {
  loading.value = true
  try {
    const [myJobs, catData] = await Promise.all([
      http.get('/jobs/mine'),
      categoryTree.value.length ? Promise.resolve({ tree: categoryTree.value }) : http.get('/categories/tree')
    ])
    jobs.value = myJobs
    categoryTree.value = catData.tree || []
  } finally {
    loading.value = false
  }
}

function openDrawer(row) {
  rawJdText.value = ''
  jdParseMeta.modelUsed = ''
  jdParseMeta.degraded = false
  jdParseMeta.semanticTags = []
  if (!row) {
    editingId.value = null
    Object.assign(form, {
      title: '', jobType: 'CAMPUS', categoryGroup: '互联网与IT技术', category: '后端开发', city: '广州',
      salaryMin: 12, salaryMax: 18, salaryMonths: 14, degreeLevel: 2,
      expMinYears: 0, expMaxYears: 2, expLabel: '应届生/校招', description: '', requirements: ''
    })
    categoryPath.value = ['互联网与IT技术', '后端开发']
    requiredSkillsText.value = ''
    preferredSkillsText.value = ''
    welfareText.value = '14薪, 周末双休, 导师带教'
  } else {
    editingId.value = row.job.id
    Object.assign(form, {
      title: row.job.title,
      jobType: row.job.jobType,
      categoryGroup: row.job.categoryGroup || '互联网与IT技术',
      category: row.job.category,
      city: row.job.city,
      district: row.job.district,
      address: row.job.address,
      salaryMin: row.job.salaryMin,
      salaryMax: row.job.salaryMax,
      salaryMonths: row.job.salaryMonths,
      degreeLevel: row.job.degreeLevel,
      expMinYears: row.job.expMinYears,
      expMaxYears: row.job.expMaxYears,
      expLabel: row.job.expLabel,
      description: row.job.description,
      requirements: row.job.requirements
    })
    categoryPath.value = [row.job.categoryGroup || '互联网与IT技术', row.job.category]
    requiredSkillsText.value = (row.requiredSkills || []).map((s) => s.normalizedName).join(', ')
    preferredSkillsText.value = (row.preferredSkills || []).map((s) => s.normalizedName).join(', ')
    welfareText.value = (row.welfareTags || []).join(', ')
  }
  drawerVisible.value = true
}

function splitTags(s) {
  return (s || '').split(/[,，、\n]/).map((x) => x.trim()).filter(Boolean)
}

function fillSampleJd() {
  rawJdText.value = `Java后端与AI应用开发工程师（2027届校招）
工作地点：广州天河区科韵路软件园 | 薪资：14K-22K·14薪 | 本科及以上 | 周末双休、弹性打卡、导师带教、六险一金
岗位职责：
1. 负责企业智能招聘与文档分析平台的后端核心接口设计与研发；
2. 参与 Spring AI 与大模型应用接入，完成 Embedding 向量化与缓存性能优化；
3. 配合前端 Vue 3 团队完成业务联调与稳定性保障。
任职要求：
1. 计算机、软件工程相关专业本科及以上学历，2027届应届毕业生优先；
2. 扎实的 Java 基础，熟练使用 Spring Boot、MyBatis-Plus、MySQL、Redis；
3. 了解 Docker、RabbitMQ、Spring AI 或 RAG 检索者优先加分。`
}

async function parseRawJd() {
  if (!rawJdText.value.trim()) {
    return ElMessage.warning('请先粘贴原始 JD 文本')
  }
  parsingJd.value = true
  try {
    const res = await http.post('/jobs/parse-jd', { rawText: rawJdText.value })
    const d = res.draft || {}
    Object.assign(form, {
      title: d.title || form.title,
      jobType: d.jobType || form.jobType,
      categoryGroup: d.categoryGroup || form.categoryGroup,
      category: d.category || form.category,
      city: d.city || form.city,
      district: d.district || '',
      address: d.address || '',
      salaryMin: d.salaryMin ?? form.salaryMin,
      salaryMax: d.salaryMax ?? form.salaryMax,
      salaryMonths: d.salaryMonths ?? form.salaryMonths,
      degreeLevel: d.degreeLevel ?? form.degreeLevel,
      expMinYears: d.expMinYears ?? form.expMinYears,
      expMaxYears: d.expMaxYears ?? form.expMaxYears,
      expLabel: d.expLabel || form.expLabel,
      description: d.description || form.description,
      requirements: d.requirements || form.requirements
    })
    categoryPath.value = [form.categoryGroup, form.category]
    requiredSkillsText.value = (d.requiredSkills || []).join(', ')
    preferredSkillsText.value = (d.preferredSkills || []).join(', ')
    welfareText.value = (d.welfareTags || []).join(', ')
    jdParseMeta.modelUsed = res.modelUsed || ''
    jdParseMeta.degraded = !!res.degraded
    jdParseMeta.semanticTags = res.semanticTags || []
    ElMessage.success(res.degraded ? '已通过降级规则解析并回填表单，请核对细节' : 'AI 解析完成，已自动填充表单并归一化技能！')
  } finally {
    parsingJd.value = false
  }
}

async function saveJob() {
  if (!form.title || !form.description || !form.requirements) {
    return ElMessage.warning('请完整填写岗位名称、职责和要求')
  }
  saving.value = true
  try {
    const payload = {
      ...form,
      requiredSkills: splitTags(requiredSkillsText.value),
      preferredSkills: splitTags(preferredSkillsText.value),
      welfareTags: splitTags(welfareText.value),
      semanticTags: jdParseMeta.semanticTags
    }
    if (editingId.value) {
      await http.put(`/jobs/${editingId.value}`, payload)
      ElMessage.success('岗位已更新')
    } else {
      await http.post('/jobs', payload)
      ElMessage.success('岗位已提交（管理员审核通过后进入推荐池）')
    }
    drawerVisible.value = false
    await loadJobs()
  } finally {
    saving.value = false
  }
}

async function confirmOffline(row) {
  try {
    await ElMessageBox.confirm(`确认将岗位「${row.job.title}」下架吗？下架后将不再出现在职位广场和推荐池。`, '下架确认', {
      type: 'warning',
      confirmButtonText: '确认下架',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  await changeStatus(row.job.id, 'OFFLINE')
}

async function changeStatus(id, status) {
  await http.patch(`/jobs/${id}/status`, { status })
  ElMessage.success('岗位状态已更新')
  await loadJobs()
}

onMounted(loadJobs)
</script>

<style scoped>
.hr-head {
  padding: 20px 24px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 18px;
}
.status-filter-row {
  margin-bottom: 14px;
  overflow-x: auto;
}
.reject-reason-tip {
  margin-top: 4px;
  font-size: 12px;
  color: #dc2626;
  background: #fef2f2;
  padding: 3px 8px;
  border-radius: 4px;
  display: inline-block;
}
.jd-parse-box {
  background: linear-gradient(135deg, #f0fbfa 0%, #f8fafc 100%);
  border: 1px solid #cceeee;
  border-radius: 10px;
  padding: 14px 16px;
  margin-bottom: 18px;
}
.jp-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}
.jp-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--brand-primary-dark);
}
.jp-sub {
  display: block;
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 2px;
}
.jp-actions {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 10px;
}
</style>
