<template>
  <div class="page-container">
    <!-- 顶部流水线说明卡 -->
    <div class="pipeline-banner boss-card">
      <div class="pb-left">
        <div class="pb-badge">AI 智能简历解析引擎</div>
        <h2>多格式简历异步解析与人工校对工作台</h2>
        <p>
          支持 <strong>PDF（含扫描件自动 OCR）、DOCX、JPG/PNG/BMP</strong>。系统在服务端先完成
          <strong>本地隐私脱敏（手机号 / 邮箱 / 微信 / QQ 占位替换）</strong>，再通过大模型精准抽取结构化档案。
        </p>
      </div>
      <div class="pb-steps">
        <div class="p-step"><span>1</span> 魔数校验上传</div>
        <div class="p-arrow">→</div>
        <div class="p-step"><span>2</span> 文档解析 / OCR</div>
        <div class="p-arrow">→</div>
        <div class="p-step"><span>3</span> 本地脱敏 + AI 抽取</div>
        <div class="p-arrow">→</div>
        <div class="p-step"><span>4</span> 左右对照人工校对</div>
      </div>
    </div>

    <!-- 上传区 + 历史任务 -->
    <div class="top-grid">
      <div class="upload-card boss-card">
        <h3 class="section-title">上传简历附件</h3>
        <el-upload
          drag
          :show-file-list="false"
          :before-upload="handleUpload"
          accept=".pdf,.docx,.png,.jpg,.jpeg,.bmp"
          :disabled="uploading"
        >
          <el-icon class="upload-icon"><UploadFilled /></el-icon>
          <div class="el-upload__text">
            将简历拖到此处，或 <em>点击选择文件</em>
          </div>
          <template #tip>
            <div class="el-upload__tip">
              支持 PDF / DOCX / PNG / JPG / BMP（≤15MB），扫描 PDF 与图片自动触发 Tesseract OCR（chi_sim+eng）
            </div>
          </template>
        </el-upload>

        <!-- 实时异步进度条 -->
        <div v-if="activeTask" class="progress-panel">
          <div class="prog-head">
            <span class="prog-file">{{ activeTask.originalFilename }}</span>
            <el-tag :type="statusTagType(activeTask.status)" size="small">
              {{ statusText(activeTask.status) }}
            </el-tag>
          </div>
          <el-progress
            :percentage="activeTask.progress || 0"
            :status="activeTask.status === 'FAILED' ? 'exception' : activeTask.progress === 100 ? 'success' : ''"
            :stroke-width="10"
          />
          <div class="prog-meta">
            <span v-if="activeTask.modelUsed">模型/模式：<strong>{{ activeTask.modelUsed }}</strong></span>
            <span v-if="activeTask.usedOcr">
              已触发 OCR <template v-if="activeTask.ocrConfidence">（置信度 {{ activeTask.ocrConfidence }}%）</template>
            </span>
            <span v-if="activeTask.durationMs">耗时：{{ (activeTask.durationMs / 1000).toFixed(2) }}s</span>
          </div>
          <el-alert
            v-if="activeTask.status === 'FAILED'"
            type="error"
            :closable="false"
            show-icon
            :title="activeTask.errorMessage || '解析失败'"
            style="margin-top: 10px"
          >
            <template #default>
              <el-button size="small" type="danger" plain @click="retryTask(activeTask.id)" style="margin-top: 6px">
                重新解析
              </el-button>
            </template>
          </el-alert>
        </div>
      </div>

      <div class="history-card boss-card">
        <div class="hc-head">
          <div style="display: flex; align-items: center; gap: 8px; flex-wrap: wrap">
            <h3 class="section-title" style="margin: 0">最近解析任务</h3>
            <el-tag size="small" type="info" effect="plain">
              {{ auth.role === 'ADMIN' ? '管理员全平台视图' : '仅本人可见' }}
            </el-tag>
          </div>
          <el-button link type="primary" @click="loadTasks">刷新</el-button>
        </div>
        <el-empty v-if="tasks.length === 0" description="你还没有上传解析过简历，快去左侧上传自己的简历吧" :image-size="60" />
        <div v-else class="task-list">
          <div
            v-for="t in tasks"
            :key="t.id"
            class="task-row"
            :class="{ active: activeTask?.id === t.id }"
            @click="switchTask(t.id)"
          >
            <div class="tr-top">
              <span class="tr-name">{{ t.originalFilename }}</span>
              <div style="display: flex; align-items: center; gap: 6px; flex-shrink: 0">
                <el-tag size="small" :type="statusTagType(t.status)">{{ statusText(t.status) }}</el-tag>
                <el-button link type="danger" size="small" @click.stop="removeTask(t.id)">删除</el-button>
              </div>
            </div>
            <div class="tr-sub">
              <span>{{ t.fileType }}</span>
              <span v-if="t.usedOcr">OCR</span>
              <span v-if="t.modelUsed">{{ t.modelUsed }}</span>
              <span v-if="t.durationMs">{{ (t.durationMs / 1000).toFixed(1) }}s</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 左右分栏人工校对工作台 -->
    <div v-if="activeTask && draft" class="review-workbench">
      <div class="rw-header">
        <div>
          <h3 class="section-title" style="margin: 0">
            左右对照人工校对（确认后正式生成人才画像与语义向量）
            <el-tag v-if="isDirty" size="small" type="warning" effect="plain">有未保存修改</el-tag>
          </h3>
        </div>
        <div class="rw-actions">
          <el-button @click="retryTask(activeTask.id)">重新解析</el-button>
          <el-button type="primary" size="large" :loading="saving" @click="confirmDraft">
            确认无误，保存并生成人才画像
          </el-button>
        </div>
      </div>

      <el-alert
        v-if="activeTask.warnings?.length"
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 16px"
        title="系统检测到以下待确认提示："
      >
        <ul class="warn-ul">
          <li v-for="(w, idx) in activeTask.warnings" :key="idx">{{ w }}</li>
        </ul>
      </el-alert>

      <div class="split-review">
        <!-- 左侧：原始文件安全 Blob 预览 / 脱敏文本对照（不再把 JWT 拼入 URL） -->
        <div class="preview-pane boss-card">
          <el-tabs v-model="leftTab">
            <el-tab-pane label="原始简历预览" name="original">
              <div class="file-viewer" v-loading="previewLoading">
                <iframe
                  v-if="activeTask.fileType === 'PDF' && previewBlobUrl"
                  :src="previewBlobUrl"
                  class="pdf-frame"
                  title="原始 PDF 简历预览"
                />
                <img
                  v-else-if="activeTask.fileType === 'IMAGE' && previewBlobUrl"
                  :src="previewBlobUrl"
                  class="img-preview"
                  alt="原始简历图片"
                />
                <div v-else-if="activeTask.fileType === 'DOCX'" class="docx-text-preview">
                  <el-tag type="info" size="small" style="margin-bottom: 10px">DOCX 提取正文预览</el-tag>
                  <pre class="raw-pre">{{ activeTask.desensitizedText || '暂无预览文本' }}</pre>
                </div>
                <el-empty v-else-if="!previewLoading" description="原始文件预览暂不可用，可切换右侧脱敏日志核对" :image-size="60" />
              </div>
            </el-tab-pane>
            <el-tab-pane label="隐私脱敏日志（发给AI）" name="desensitized">
              <el-alert
                type="success"
                :closable="false"
                show-icon
                title="隐私保护验证：手机号、邮箱、身份证、微信号、QQ 已在本地替换为占位符，未直接发送至外部大模型。"
                style="margin-bottom: 12px"
              />
              <pre class="raw-pre">{{ activeTask.desensitizedText || '暂无脱敏文本' }}</pre>
            </el-tab-pane>
          </el-tabs>
        </div>

        <!-- 右侧：结构化表单校对 -->
        <div class="form-pane boss-card">
          <el-form :model="draft" label-position="top" size="default">
            <h4 class="sub-head">1. 基本信息与求职意向</h4>
            <el-row :gutter="12">
              <el-col :xs="24" :sm="12">
                <el-form-item label="简历名称">
                  <el-input v-model="draft.title" />
                </el-form-item>
              </el-col>
              <el-col :xs="12" :sm="6">
                <el-form-item label="姓名">
                  <el-input v-model="draft.candidateName" placeholder="请核对姓名" />
                </el-form-item>
              </el-col>
              <el-col :xs="6" :sm="3">
                <el-form-item label="性别">
                  <el-input v-model="draft.gender" placeholder="男/女" />
                </el-form-item>
              </el-col>
              <el-col :xs="6" :sm="3">
                <el-form-item label="年龄">
                  <el-input-number v-model="draft.age" :min="16" :max="65" :controls="false" style="width: 100%" />
                </el-form-item>
              </el-col>
              <el-col :xs="24" :sm="8">
                <el-form-item label="手机号（本地回填）">
                  <el-input v-model="draft.phone" />
                </el-form-item>
              </el-col>
              <el-col :xs="24" :sm="10">
                <el-form-item label="电子邮箱（本地回填）">
                  <el-input v-model="draft.email" />
                </el-form-item>
              </el-col>
              <el-col :xs="12" :sm="6">
                <el-form-item label="最高学历">
                  <el-select v-model="draft.highestDegreeLevel" style="width: 100%">
                    <el-option :value="1" label="大专" />
                    <el-option :value="2" label="本科" />
                    <el-option :value="3" label="硕士" />
                    <el-option :value="4" label="博士" />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :xs="12" :sm="8">
                <el-form-item label="期望岗位">
                  <el-input v-model="draft.expectedPosition" placeholder="如 Java后端开发" />
                </el-form-item>
              </el-col>
              <el-col :xs="12" :sm="5">
                <el-form-item label="期望城市">
                  <el-input v-model="draft.expectedCity" placeholder="广州" />
                </el-form-item>
              </el-col>
              <el-col :xs="12" :sm="5">
                <el-form-item label="求职类型">
                  <el-select v-model="draft.jobType" style="width: 100%">
                    <el-option value="CAMPUS" label="校招" />
                    <el-option value="INTERN" label="实习" />
                    <el-option value="FULLTIME" label="社招" />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :xs="12" :sm="6">
                <el-form-item label="毕业年份">
                  <el-input-number v-model="draft.graduationYear" :min="2000" :max="2035" :controls="false" style="width: 100%" />
                </el-form-item>
              </el-col>
              <el-col :xs="12" :sm="6">
                <el-form-item label="经验年限">
                  <el-input-number v-model="draft.totalExpYears" controls-position="right" :min="0" :max="25" :step="0.5" style="width: 100%" />
                </el-form-item>
              </el-col>
              <el-col :xs="24" :sm="18">
                <el-form-item label="期望月薪区间（单位：K/月）">
                  <div style="display: flex; align-items: center; gap: 8px; flex-wrap: wrap">
                    <el-input-number v-model="draft.expectedSalaryMin" controls-position="right" :min="1" :max="100" style="width: 110px" />
                    <span>至</span>
                    <el-input-number v-model="draft.expectedSalaryMax" controls-position="right" :min="1" :max="120" style="width: 110px" />
                    <span>K</span>
                  </div>
                </el-form-item>
              </el-col>
            </el-row>

            <h4 class="sub-head">
              <span>2. 技能标签与熟练度（标准词典归一化）</span>
              <div class="sub-head-inline">
                <el-input v-model="newSkillInput" size="small" placeholder="输入技能如 SpringBoot" style="width: 145px" @keyup.enter="addSkill" />
                <el-button size="small" type="primary" plain @click="addSkill">添加</el-button>
              </div>
            </h4>
            <div class="skill-tags-wrap">
              <div v-for="(sk, i) in draft.skills" :key="i" class="skill-edit-chip">
                <span class="sk-name">{{ sk.normalizedName || sk.rawName }}</span>
                <el-select v-model="sk.proficiency" size="small" style="width: 74px">
                  <el-option value="了解" label="了解" />
                  <el-option value="熟悉" label="熟悉" />
                  <el-option value="熟练" label="熟练" />
                  <el-option value="精通" label="精通" />
                </el-select>
                <button type="button" class="sk-del" aria-label="删除技能" @click="draft.skills.splice(i, 1)">×</button>
              </div>
            </div>

            <h4 class="sub-head">
              <span>3. 教育经历</span>
              <el-button link type="primary" @click="addEdu">+ 添加教育</el-button>
            </h4>
            <div v-for="(edu, i) in draft.educations" :key="i" class="item-card">
              <div class="inline-row">
                <el-input v-model="edu.schoolName" placeholder="学校名称" style="flex: 1.5; min-width: 130px" />
                <el-input v-model="edu.major" placeholder="专业" style="flex: 1.2; min-width: 110px" />
                <el-input v-model="edu.gpaOrRank" placeholder="GPA/排名" style="flex: 0.9; min-width: 90px" />
                <el-input v-model="edu.startDate" placeholder="入学" style="width: 92px" />
                <el-input v-model="edu.endDate" placeholder="毕业" style="width: 92px" />
                <el-button link type="danger" @click="draft.educations.splice(i, 1)">删除</el-button>
              </div>
            </div>

            <h4 class="sub-head">
              <span>4. 实习 / 工作经历</span>
              <el-button link type="primary" @click="addExp">+ 添加经历</el-button>
            </h4>
            <div v-for="(exp, i) in draft.experiences" :key="i" class="item-card">
              <div class="inline-row" style="margin-bottom: 8px">
                <el-input v-model="exp.companyName" placeholder="公司名称" style="flex: 1.4; min-width: 130px" />
                <el-input v-model="exp.jobTitle" placeholder="岗位名称" style="flex: 1.2; min-width: 110px" />
                <el-input v-model="exp.startDate" placeholder="开始" style="width: 92px" />
                <el-input v-model="exp.endDate" placeholder="结束" style="width: 92px" />
                <el-button link type="danger" @click="draft.experiences.splice(i, 1)">删除</el-button>
              </div>
              <el-input v-model="exp.description" type="textarea" :rows="2" placeholder="工作内容与成果" />
            </div>

            <h4 class="sub-head">
              <span>5. 项目经历</span>
              <el-button link type="primary" @click="addProj">+ 添加项目</el-button>
            </h4>
            <div v-for="(proj, i) in draft.projects" :key="i" class="item-card">
              <div class="inline-row" style="margin-bottom: 8px">
                <el-input v-model="proj.projectName" placeholder="项目名称" style="flex: 1.5; min-width: 130px" />
                <el-input v-model="proj.roleName" placeholder="担任角色" style="flex: 0.9; min-width: 90px" />
                <el-input v-model="proj.techStack" placeholder="技术栈" style="flex: 1.4; min-width: 120px" />
                <el-button link type="danger" @click="draft.projects.splice(i, 1)">删除</el-button>
              </div>
              <el-input v-model="proj.description" type="textarea" :rows="2" placeholder="项目描述" style="margin-bottom: 6px" />
              <el-input v-model="proj.achievements" placeholder="核心成果与量化指标" />
            </div>

            <h4 class="sub-head">
              <span>6. 荣誉证书与画像摘要</span>
              <div class="sub-head-inline">
                <el-input v-model="newCertInput" size="small" placeholder="输入证书如 英语六级" style="width: 145px" @keyup.enter="addCert" />
                <el-button size="small" plain @click="addCert">添加证书</el-button>
              </div>
            </h4>
            <div v-if="draft.certificates?.length" style="display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 12px">
              <el-tag
                v-for="(c, i) in draft.certificates"
                :key="i"
                closable
                type="warning"
                effect="light"
                @close="draft.certificates.splice(i, 1)"
              >{{ c }}</el-tag>
            </div>
            <el-form-item label="自我评价">
              <el-input v-model="draft.selfSummary" type="textarea" :rows="2" />
            </el-form-item>
            <el-form-item label="AI 人才画像摘要">
              <el-input v-model="draft.profileSummary" type="textarea" :rows="2" />
            </el-form-item>
          </el-form>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, watch, onMounted, onUnmounted } from 'vue'
import { useRouter, onBeforeRouteLeave } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../api/request'
import { useAuthStore } from '../stores/auth'
import { formatTaskStatus, taskStatusTagType } from '../constants/enums'

const router = useRouter()
const auth = useAuthStore()

const ALLOWED_EXTS = new Set(['pdf', 'docx', 'png', 'jpg', 'jpeg', 'bmp'])
const MAX_UPLOAD_BYTES = 15 * 1024 * 1024
const MAX_POLL_MS = 90_000

const uploading = ref(false)
const saving = ref(false)
const tasks = ref([])
const activeTask = ref(null)
const draft = ref(null)
const leftTab = ref('original')
const newSkillInput = ref('')
const newCertInput = ref('')
const previewBlobUrl = ref('')
const previewLoading = ref(false)
const isDirty = ref(false)
let suppressDirty = false
let pollTimer = null
let pollSeq = 0
let previewSeq = 0

function statusText(st) {
  return formatTaskStatus(st)
}

function statusTagType(st) {
  return taskStatusTagType(st)
}

function revokePreview() {
  if (previewBlobUrl.value) {
    URL.revokeObjectURL(previewBlobUrl.value)
    previewBlobUrl.value = ''
  }
}

async function loadPreviewBlob(task) {
  const seq = ++previewSeq
  revokePreview()
  if (!task || !['PDF', 'IMAGE'].includes(task.fileType)) return
  previewLoading.value = true
  try {
    const blob = await http.get(`/resume-tasks/${task.id}/file`, {
      responseType: 'blob',
      silentError: true
    })
    if (seq !== previewSeq) return
    if (blob instanceof Blob && blob.size > 0) {
      previewBlobUrl.value = URL.createObjectURL(blob)
    }
  } catch {
    if (seq === previewSeq) revokePreview()
  } finally {
    if (seq === previewSeq) previewLoading.value = false
  }
}

watch(
  draft,
  () => {
    if (!suppressDirty && draft.value) {
      isDirty.value = true
    }
  },
  { deep: true }
)

async function confirmDiscardIfDirty() {
  if (!isDirty.value) return true
  try {
    await ElMessageBox.confirm('当前校对表单存在未保存的修改，切换将丢失更改，确认继续吗？', '未保存提醒', {
      type: 'warning',
      confirmButtonText: '放弃修改',
      cancelButtonText: '继续编辑'
    })
    isDirty.value = false
    return true
  } catch {
    return false
  }
}

onBeforeRouteLeave(async () => {
  return await confirmDiscardIfDirty()
})

async function loadTasks() {
  tasks.value = await http.get('/resume-tasks')
  if (tasks.value.length === 0) {
    activeTask.value = null
    draft.value = null
    revokePreview()
    return
  }
  if (!activeTask.value || !tasks.value.some((t) => t.id === activeTask.value.id)) {
    await selectTask(tasks.value[0].id)
  }
}

async function switchTask(taskId) {
  if (activeTask.value?.id === taskId) return
  if (!(await confirmDiscardIfDirty())) return
  await selectTask(taskId)
}

async function removeTask(taskId) {
  try {
    await ElMessageBox.confirm('确认删除该条简历解析记录吗？', '删除确认', { type: 'warning' })
  } catch {
    return
  }
  await http.delete(`/resume-tasks/${taskId}`)
  ElMessage.success('解析任务已删除')
  if (activeTask.value?.id === taskId) {
    stopPolling()
    revokePreview()
    activeTask.value = null
    draft.value = null
    isDirty.value = false
  }
  await loadTasks()
}

function setDraftClean(rawDraft) {
  suppressDirty = true
  draft.value = rawDraft ? normalizeDraftForForm(rawDraft) : null
  isDirty.value = false
  setTimeout(() => {
    suppressDirty = false
  }, 0)
}

async function selectTask(taskId) {
  const detail = await http.get(`/resume-tasks/${taskId}`)
  activeTask.value = detail
  setDraftClean(detail.extractedDraft)
  loadPreviewBlob(detail)
  if (['UPLOADED', 'EXTRACTING', 'OCR_RUNNING', 'AI_PARSING'].includes(detail.status)) {
    startPolling(taskId)
  } else {
    stopPolling()
  }
}

function normalizeDraftForForm(d) {
  return {
    title: d.title || '',
    candidateName: d.candidateName || '',
    gender: d.gender || '',
    age: d.age || null,
    phone: d.phone || '',
    email: d.email || '',
    currentCity: d.currentCity || '',
    highestDegreeLevel: d.highestDegreeLevel || 2,
    highestDegreeName: d.highestDegreeName || '本科',
    graduationYear: d.graduationYear || 2027,
    totalExpYears: Number(d.totalExpYears || 0),
    expectedPosition: d.expectedPosition || '',
    expectedCity: d.expectedCity || '广州',
    expectedSalaryMin: d.expectedSalaryMin || 8,
    expectedSalaryMax: d.expectedSalaryMax || 15,
    jobType: d.jobType || 'CAMPUS',
    selfSummary: d.selfSummary || '',
    certificates: Array.isArray(d.certificates) ? [...d.certificates] : [],
    semanticTags: Array.isArray(d.semanticTags) ? [...d.semanticTags] : [],
    profileSummary: d.profileSummary || '',
    educations: Array.isArray(d.educations) ? d.educations.map((e) => ({ gpaOrRank: '', ...e })) : [],
    experiences: Array.isArray(d.experiences) ? d.experiences.map((x) => ({ ...x })) : [],
    projects: Array.isArray(d.projects) ? d.projects.map((p) => ({ ...p })) : [],
    skills: Array.isArray(d.skills) ? d.skills.map((s) => ({ proficiency: '熟悉', ...s })) : []
  }
}

async function handleUpload(file) {
  const ext = (file.name.split('.').pop() || '').toLowerCase()
  if (ext === 'webp') {
    ElMessage.warning('暂不支持 WebP 格式，请转为 PNG、JPG、PDF 或 DOCX 后上传')
    return false
  }
  if (!ALLOWED_EXTS.has(ext)) {
    ElMessage.warning('仅支持 PDF、DOCX、PNG、JPG、JPEG、BMP 格式简历')
    return false
  }
  if (file.size > MAX_UPLOAD_BYTES) {
    ElMessage.warning('单个简历文件大小不能超过 15MB')
    return false
  }

  const fd = new FormData()
  fd.append('file', file)
  uploading.value = true
  try {
    const task = await http.post('/resume-tasks/upload', fd, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
    ElMessage.success('文件上传成功，后台正在异步解析')
    activeTask.value = task
    setDraftClean(null)
    loadPreviewBlob(task)
    await loadTasks()
    startPolling(task.id)
  } finally {
    uploading.value = false
  }
  return false
}

function startPolling(taskId) {
  stopPolling()
  const mySeq = ++pollSeq
  const startedAt = Date.now()

  const tick = async () => {
    if (mySeq !== pollSeq) return
    if (Date.now() - startedAt > MAX_POLL_MS) {
      stopPolling()
      ElMessage.warning('解析耗时较长，请点击右上角「刷新」查看最新进度')
      return
    }
    try {
      const detail = await http.get(`/resume-tasks/${taskId}`, { silentError: true })
      if (mySeq !== pollSeq) return
      activeTask.value = detail
      const idx = tasks.value.findIndex((t) => t.id === taskId)
      if (idx >= 0) tasks.value[idx] = detail
      if (['WAITING_CONFIRM', 'COMPLETED', 'FAILED'].includes(detail.status)) {
        stopPolling()
        if (detail.extractedDraft) {
          setDraftClean(detail.extractedDraft)
        }
        if (detail.status === 'WAITING_CONFIRM') {
          ElMessage.success('解析完成，请在下方对照原文核对后确认入库')
        }
        return
      }
      pollTimer = setTimeout(tick, 1500)
    } catch {
      stopPolling()
    }
  }
  pollTimer = setTimeout(tick, 1500)
}

function stopPolling() {
  pollSeq++
  if (pollTimer) {
    clearTimeout(pollTimer)
    pollTimer = null
  }
}

async function retryTask(taskId) {
  const detail = await http.post(`/resume-tasks/${taskId}/retry`)
  activeTask.value = detail
  ElMessage.info('已重新发起解析任务')
  startPolling(taskId)
}

function addSkill() {
  const val = newSkillInput.value.trim()
  if (!val || !draft.value) return
  draft.value.skills.push({ rawName: val, normalizedName: val, proficiency: '熟悉' })
  newSkillInput.value = ''
}

function addCert() {
  const val = newCertInput.value.trim()
  if (!val || !draft.value) return
  if (!draft.value.certificates.includes(val)) {
    draft.value.certificates.push(val)
  }
  newCertInput.value = ''
}

function addEdu() {
  draft.value.educations.push({ schoolName: '', major: '', gpaOrRank: '', degreeLevel: 2, degreeName: '本科', startDate: '', endDate: '' })
}
function addExp() {
  draft.value.experiences.push({ companyName: '', jobTitle: '', startDate: '', endDate: '', isInternship: 1, description: '' })
}
function addProj() {
  draft.value.projects.push({ projectName: '', roleName: '', techStack: '', description: '', achievements: '' })
}

async function confirmDraft() {
  if (!activeTask.value || !draft.value) return
  saving.value = true
  try {
    const profile = await http.post(`/resume-tasks/${activeTask.value.id}/confirm`, draft.value)
    isDirty.value = false
    ElMessage.success('简历已入库并成功生成人才画像！')
    router.push({ path: '/talent-profile', query: { id: profile.resume.id } })
  } finally {
    saving.value = false
  }
}

watch(
  () => auth.user?.userId,
  () => {
    stopPolling()
    revokePreview()
    tasks.value = []
    activeTask.value = null
    draft.value = null
    isDirty.value = false
    if (auth.isLoggedIn) loadTasks()
  }
)

onMounted(loadTasks)
onUnmounted(() => {
  stopPolling()
  revokePreview()
})
</script>

<style scoped>
.pipeline-banner {
  padding: 22px 26px;
  background: linear-gradient(135deg, #1b2832 0%, #0d4a4f 100%);
  color: #fff;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 20px;
  margin-bottom: 18px;
}
.pb-badge {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 12px;
  background: rgba(0, 190, 189, 0.25);
  color: #6df2f0;
  font-size: 12px;
  margin-bottom: 8px;
}
.pipeline-banner h2 {
  margin: 0 0 6px;
  font-size: 20px;
}
.pipeline-banner p {
  margin: 0;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.84);
  max-width: 560px;
  line-height: 1.6;
}
.pb-steps {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.p-step {
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.16);
  padding: 8px 12px;
  border-radius: 10px;
  font-size: 12.5px;
  display: flex;
  align-items: center;
  gap: 6px;
}
.p-step span {
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: var(--brand-primary);
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 11px;
}
.p-arrow {
  color: #6df2f0;
  font-weight: 700;
}
.top-grid {
  display: grid;
  grid-template-columns: 1.3fr 1fr;
  gap: 18px;
  margin-bottom: 20px;
}
.upload-card,
.history-card {
  padding: 20px;
  min-width: 0;
}
.upload-icon {
  font-size: 42px;
  color: var(--brand-primary);
}
.progress-panel {
  margin-top: 16px;
  padding: 14px;
  background: #f7fbfb;
  border: 1px solid #d7efef;
  border-radius: 10px;
}
.prog-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.prog-file {
  font-weight: 600;
  font-size: 13.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.prog-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 8px;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.hc-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.task-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 260px;
  overflow-y: auto;
}
.task-row {
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--border-light);
  cursor: pointer;
  transition: all 0.15s;
}
.task-row:hover,
.task-row.active {
  border-color: var(--brand-primary);
  background: #f3fcfc;
}
.tr-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.tr-name {
  font-size: 13.5px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tr-sub {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-muted);
}
.review-workbench {
  margin-top: 10px;
}
.rw-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 14px;
}
.rw-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}
.warn-ul {
  margin: 4px 0 0;
  padding-left: 18px;
  font-size: 13px;
}
.split-review {
  display: grid;
  grid-template-columns: 0.92fr 1.08fr;
  gap: 18px;
  align-items: start;
}
.preview-pane,
.form-pane {
  padding: 18px 20px;
  min-width: 0;
}
.preview-pane {
  position: sticky;
  top: 72px;
}
.file-viewer {
  min-height: 480px;
}
.pdf-frame {
  width: 100%;
  height: 660px;
  border: 1px solid var(--border-light);
  border-radius: 8px;
}
.img-preview {
  width: 100%;
  border-radius: 8px;
  border: 1px solid var(--border-light);
}
.raw-pre {
  margin: 0;
  padding: 14px;
  background: #f8fafc;
  border-radius: 8px;
  border: 1px solid var(--border-light);
  max-height: 620px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12.5px;
  line-height: 1.7;
  color: #334155;
}
.sub-head {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--brand-primary-dark);
  margin: 14px 0 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}
.sub-head-inline {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.skill-tags-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px;
  background: #f8fbfb;
  border-radius: 8px;
  border: 1px solid #e2f1f0;
}
.skill-edit-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border-radius: 6px;
  background: #fff;
  border: 1px solid #cceae9;
}
.sk-name {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-main);
}
.sk-del {
  border: none;
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
  font-size: 16px;
  line-height: 1;
  padding: 0 2px;
}
.sk-del:hover {
  color: #ef4444;
}
.item-card {
  padding: 10px;
  background: #f9fafb;
  border-radius: 8px;
  border: 1px solid var(--border-light);
  margin-bottom: 10px;
}
.inline-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
@media (max-width: 960px) {
  .pipeline-banner {
    flex-direction: column;
    align-items: flex-start;
    padding: 18px;
  }
  .top-grid,
  .split-review {
    grid-template-columns: 1fr;
  }
  .preview-pane {
    position: static;
  }
  .pdf-frame {
    height: 420px;
  }
}
</style>
