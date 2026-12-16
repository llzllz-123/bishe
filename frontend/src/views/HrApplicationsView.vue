<template>
  <div class="page-container">
    <div class="hra-head boss-card">
      <div>
        <h2 style="margin: 0 0 4px; font-size: 19px">企业 HR 投递初筛与面试邀约工作台</h2>
        <p style="margin: 0; font-size: 13px; color: var(--text-muted)">
          每份投递自动附带六维匹配快照与技能差距摘要，支持按匹配分优先排序并一站式推进初筛、面试与录用。
        </p>
      </div>
      <div class="hra-pills">
        <span class="hp-chip">待筛选 <b>{{ statusCounts.PENDING || 0 }}</b></span>
        <span class="hp-chip teal">初筛通过 <b>{{ statusCounts.SCREENED || 0 }}</b></span>
        <span class="hp-chip warn">面试中 <b>{{ statusCounts.INTERVIEW || 0 }}</b></span>
        <span class="hp-chip ok">已发 Offer <b>{{ statusCounts.OFFER || 0 }}</b></span>
      </div>
    </div>

    <div class="boss-card" style="padding: 18px 20px">
      <!-- 筛选条 -->
      <div class="filter-bar">
        <el-select v-model="filters.jobId" placeholder="筛选投递岗位" clearable class="fb-job" @change="loadApps">
          <el-option v-for="j in myJobs" :key="j.job.id" :value="j.job.id" :label="j.job.title" />
        </el-select>
        <el-select v-model="filters.status" style="width: 140px" @change="loadApps">
          <el-option value="ALL" label="全部状态" />
          <el-option value="PENDING" label="待筛选" />
          <el-option value="SCREENED" label="初筛通过" />
          <el-option value="INTERVIEW" label="邀请面试" />
          <el-option value="OFFER" label="已发 Offer" />
          <el-option value="REJECTED" label="暂不匹配" />
        </el-select>
        <el-radio-group v-model="filters.sortBy" @change="loadApps">
          <el-radio-button value="score">按匹配分优先</el-radio-button>
          <el-radio-button value="time">按投递时间</el-radio-button>
        </el-radio-group>
        <el-button plain @click="loadApps">刷新</el-button>
      </div>

      <el-skeleton v-if="loading" :rows="6" animated />
      <el-empty v-else-if="!items.length" description="暂无符合条件的候选人投递记录" />

      <div v-else class="cand-app-list">
        <div v-for="row in items" :key="row.id" class="ca-card">
          <div class="ca-top">
            <div class="ca-left">
              <div class="ca-avatar">{{ (row.candidateName || '候').slice(0, 1) }}</div>
              <div style="min-width: 0; flex: 1">
                <div class="ca-name-row">
                  <strong>{{ row.candidateName }}</strong>
                  <span class="tag-pill teal">{{ row.degreeName }}</span>
                  <span class="tag-pill" v-if="row.schoolName">{{ row.schoolName }}<template v-if="row.major"> · {{ row.major }}</template></span>
                  <span class="tag-pill">{{ row.totalExpYears }}年 · 期望 {{ row.expectedCity }} {{ row.expectedSalary }}</span>
                  <el-tag :type="statusType(row.status)" size="small" effect="dark">{{ statusLabel(row.status) }}</el-tag>
                  <el-tag v-if="row.status === 'INTERVIEW' && row.studentConfirmStatus === 'CONFIRMED'" type="success" size="small">
                    学生已确认面试
                  </el-tag>
                  <el-tag v-else-if="row.status === 'INTERVIEW' && row.studentConfirmStatus === 'RESCHEDULE'" type="warning" size="small">
                    学生申请改期
                  </el-tag>
                </div>
                <div class="ca-job-line">
                  投递岗位：<b>{{ row.jobTitle }}</b>（{{ row.jobCity }} · {{ row.jobSalary }}） · 投递于 {{ row.createdAt }}
                </div>
                <div class="ca-skills">
                  <span v-for="s in (row.matchedSkills || []).slice(0, 5)" :key="'h-' + s" class="sk-chip hit">✓ {{ s }}</span>
                  <span v-for="s in (row.missingSkills || []).slice(0, 3)" :key="'m-' + s" class="sk-chip miss">✕ 缺 {{ s }}</span>
                </div>
                <div v-if="row.ruleSummary" class="ca-rule">{{ row.ruleSummary }}</div>
              </div>
            </div>

            <div class="ca-right">
              <div class="score-badge">
                <div class="sb-v">{{ Number(row.matchScoreSnapshot || 0).toFixed(1) }}</div>
                <div class="sb-l">匹配快照</div>
              </div>
            </div>
          </div>

          <!-- 面试安排条 -->
          <div v-if="row.status === 'INTERVIEW' && row.interviewTime" class="ca-interview-bar">
            面试安排：<b>{{ row.interviewTime }}</b> · {{ row.interviewLocation }}
            <span v-if="row.interviewNote">（{{ row.interviewNote }}）</span>
          </div>

          <!-- 学生改期诉求显式高亮提示（P0-6 修复：HR 可直接看见学生改期理由与建议时段） -->
          <el-alert
            v-if="row.status === 'INTERVIEW' && row.studentConfirmStatus === 'RESCHEDULE'"
            type="warning"
            show-icon
            :closable="false"
            style="margin-top: 10px"
            :title="row.latestRescheduleNote || '候选人已申请调整面试时间，请点击下方「调整面试时间」重新约面'"
          />

          <div v-if="row.hrRemark" class="ca-remark">HR 备注：{{ row.hrRemark }}</div>

          <!-- 折叠全流程时间线 -->
          <el-collapse v-if="row.timeline?.length" style="margin-top: 10px">
            <el-collapse-item :title="`查看流程时间线（${row.timeline.length} 条记录）`" :name="row.id">
              <el-timeline style="padding-left: 6px; margin-top: 6px">
                <el-timeline-item
                  v-for="(ev, idx) in row.timeline"
                  :key="idx"
                  :timestamp="ev.time"
                  :type="idx === row.timeline.length - 1 ? 'primary' : 'info'"
                  placement="top"
                >
                  <div style="font-size: 13px; color: var(--text-main)">
                    <strong>{{ ev.actor }}</strong>：{{ ev.note }}
                  </div>
                </el-timeline-item>
              </el-timeline>
            </el-collapse-item>
          </el-collapse>

          <!-- 状态流转操作行 -->
          <div class="ca-actions">
            <el-button size="small" plain @click="openProfile(row.resumeId)">查看人才画像</el-button>
            <el-button
              v-if="row.status === 'PENDING'"
              type="primary"
              size="small"
              @click="quickAdvance(row, 'SCREENED')"
            >初筛通过</el-button>
            <el-button
              v-if="['PENDING', 'SCREENED', 'INTERVIEW'].includes(row.status)"
              type="warning"
              size="small"
              @click="openInterviewModal(row)"
            >{{ row.status === 'INTERVIEW' ? '调整面试时间' : '发送面试邀请' }}</el-button>
            <el-button
              v-if="['SCREENED', 'INTERVIEW'].includes(row.status)"
              type="success"
              size="small"
              @click="confirmOffer(row)"
            >录用发 Offer</el-button>
            <el-button
              v-if="row.status !== 'REJECTED' && row.status !== 'OFFER'"
              type="danger"
              plain
              size="small"
              @click="promptReject(row)"
            >标记不合适</el-button>
          </div>
        </div>
      </div>
    </div>

    <!-- 面试邀约弹窗（使用原生日期时间选择器，杜绝硬编码过期时间） -->
    <el-dialog v-model="interviewModal" title="发送 / 调整面试邀请" width="min(500px, 92vw)">
      <el-alert
        v-if="interviewTarget?.studentConfirmStatus === 'RESCHEDULE' && interviewTarget?.latestRescheduleNote"
        type="warning"
        :closable="false"
        show-icon
        :title="interviewTarget.latestRescheduleNote"
        style="margin-bottom: 14px"
      />
      <el-form :model="interviewForm" label-position="top">
        <el-form-item label="面试时间" required>
          <el-date-picker
            v-model="interviewForm.interviewTime"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            value-format="YYYY-MM-DD HH:mm"
            :disabled-date="disablePastDate"
            placeholder="请选择面试日期与时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="面试地点 / 视频会议链接" required>
          <el-input v-model="interviewForm.interviewLocation" placeholder="例如：腾讯会议 628-991-304 或 广州市天河区软件园A座12楼" />
        </el-form-item>
        <el-form-item label="面试备注（考核重点 / 需携带材料）">
          <el-input v-model="interviewForm.interviewNote" type="textarea" :rows="3" placeholder="请提前准备核心项目演示与技术交流" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="interviewModal = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitInterview">确认发出面试邀请</el-button>
      </template>
    </el-dialog>

    <!-- 复用共享候选人完整档案抽屉 -->
    <CandidateProfileDrawer v-model="profileDrawer" :resume-id="profileResumeId" />
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../api/request'
import { formatAppStatus, appStatusTagType } from '../constants/enums'
import CandidateProfileDrawer from '../components/CandidateProfileDrawer.vue'

const loading = ref(false)
const submitting = ref(false)
const myJobs = ref([])
const items = ref([])
const statusCounts = ref({})

const filters = reactive({
  jobId: null,
  status: 'ALL',
  sortBy: 'score'
})

function defaultNextInterviewTime() {
  const d = new Date(Date.now() + 24 * 3600 * 1000)
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} 10:00`
}

function disablePastDate(date) {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return date.getTime() < today.getTime()
}

const interviewModal = ref(false)
const interviewTarget = ref(null)
const interviewForm = reactive({
  interviewTime: defaultNextInterviewTime(),
  interviewLocation: '腾讯会议（技术初面）',
  interviewNote: '请提前 5 分钟入会，准备介绍核心项目经历。'
})

const profileDrawer = ref(false)
const profileResumeId = ref(null)

function statusLabel(st) {
  return formatAppStatus(st)
}
function statusType(st) {
  return appStatusTagType(st)
}

async function init() {
  myJobs.value = await http.get('/jobs/mine')
  await loadApps()
}

async function loadApps() {
  loading.value = true
  try {
    const res = await http.get('/applications/hr', {
      params: {
        jobId: filters.jobId || undefined,
        status: filters.status,
        sortBy: filters.sortBy
      }
    })
    items.value = res.items || []
    statusCounts.value = res.statusCounts || {}
  } finally {
    loading.value = false
  }
}

async function quickAdvance(row, status, hrRemark = '') {
  const body = { status }
  if (hrRemark) body.hrRemark = hrRemark
  await http.patch(`/applications/${row.id}/status`, body)
  ElMessage.success(`已将 ${row.candidateName} 状态更新为「${statusLabel(status)}」`)
  await loadApps()
}

async function confirmOffer(row) {
  try {
    await ElMessageBox.confirm(
      `确认向候选人「${row.candidateName}」发送「${row.jobTitle}」录用 Offer 意向吗？发送后流程将进入最终录用状态。`,
      '发送录用 Offer 确认',
      { type: 'success', confirmButtonText: '确认发送 Offer', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  await quickAdvance(row, 'OFFER')
}

async function promptReject(row) {
  try {
    const { value } = await ElMessageBox.prompt(
      `确认将候选人「${row.candidateName}」标记为暂不匹配吗？可填写简要评估原因（选填）：`,
      '标记不合适确认',
      {
        type: 'warning',
        confirmButtonText: '确认标记',
        cancelButtonText: '取消',
        inputPlaceholder: '例如：核心技术栈与岗位要求存在差距'
      }
    )
    await quickAdvance(row, 'REJECTED', value || '')
  } catch {
    // Cancelled
  }
}

function openInterviewModal(row) {
  interviewTarget.value = row
  interviewForm.interviewTime = row.interviewTime || defaultNextInterviewTime()
  interviewForm.interviewLocation = row.interviewLocation || '腾讯会议（技术初面）'
  interviewForm.interviewNote = row.interviewNote || '请提前 5 分钟入会，重点交流简历核心项目。'
  interviewModal.value = true
}

async function submitInterview() {
  if (!interviewTarget.value) return
  if (!interviewForm.interviewTime || !interviewForm.interviewLocation.trim()) {
    return ElMessage.warning('请完整填写面试时间与面试地点/会议链接')
  }
  submitting.value = true
  try {
    await http.patch(`/applications/${interviewTarget.value.id}/status`, {
      status: 'INTERVIEW',
      interviewTime: interviewForm.interviewTime,
      interviewLocation: interviewForm.interviewLocation.trim(),
      interviewNote: interviewForm.interviewNote.trim()
    })
    ElMessage.success('面试邀请已发出并同步至学生端时间线')
    interviewModal.value = false
    await loadApps()
  } finally {
    submitting.value = false
  }
}

function openProfile(resumeId) {
  profileResumeId.value = resumeId
  profileDrawer.value = true
}

onMounted(init)
</script>

<style scoped>
.hra-head {
  padding: 18px 22px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
.hra-pills {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.hp-chip {
  padding: 6px 12px;
  border-radius: 8px;
  background: #f3f5f8;
  font-size: 13px;
}
.hp-chip.teal { background: #e6f9f8; color: #008a8a; }
.hp-chip.warn { background: #fffbeb; color: #b45309; }
.hp-chip.ok { background: #ecfdf5; color: #047857; }
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
  margin-bottom: 16px;
}
.fb-job {
  width: 260px;
  max-width: 100%;
}
.cand-app-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.ca-card {
  border: 1px solid var(--border-light);
  border-radius: 12px;
  padding: 16px 18px;
  background: #fff;
}
.ca-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 14px;
}
.ca-left {
  display: flex;
  gap: 12px;
  flex: 1;
  min-width: 0;
}
.ca-avatar {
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
.ca-name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 15px;
}
.ca-job-line {
  font-size: 13px;
  color: var(--text-secondary);
  margin-top: 6px;
}
.ca-skills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}
.sk-chip {
  font-size: 11.5px;
  padding: 2px 7px;
  border-radius: 4px;
}
.sk-chip.hit { background: #ecfdf5; color: #047857; border: 1px solid #a7f3d0; }
.sk-chip.miss { background: #fef2f2; color: #b91c1c; border: 1px solid #fecaca; }
.ca-rule {
  font-size: 12.5px;
  color: var(--text-muted);
  margin-top: 6px;
}
.score-badge {
  background: #e6f9f8;
  border: 1px solid #a8e8e6;
  border-radius: 10px;
  padding: 8px 14px;
  text-align: center;
  min-width: 78px;
}
.sb-v {
  font-size: 22px;
  font-weight: 800;
  color: var(--brand-primary-dark);
  line-height: 1.1;
}
.sb-l {
  font-size: 11px;
  color: var(--text-muted);
  margin-top: 2px;
}
.ca-interview-bar {
  margin-top: 10px;
  padding: 8px 12px;
  border-radius: 8px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  font-size: 12.5px;
  color: #92400e;
}
.ca-remark {
  margin-top: 8px;
  font-size: 12.5px;
  color: var(--text-secondary);
}
.ca-actions {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid #f1f4f7;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
@media (max-width: 720px) {
  .ca-top {
    flex-direction: column;
  }
  .ca-right {
    align-self: flex-start;
  }
  .fb-job {
    width: 100%;
  }
}
</style>
