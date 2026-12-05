<template>
  <div class="page-container">
    <div class="hra-head boss-card">
      <div>
        <h2 style="margin: 0 0 4px; font-size: 19px">企业 HR 投递初筛与面试邀约工作台</h2>
        <p style="margin: 0; font-size: 13px; color: var(--text-muted)">
          每份收到的简历自动附带六维匹配分与技能差距摘要，支持按匹配分优先排序并一站式推进初筛、面试邀约与录用。
        </p>
      </div>
      <div class="hra-pills">
        <span class="hp-chip">待筛选 <b>{{ statusCounts.PENDING || 0 }}</b></span>
        <span class="hp-chip teal">初筛通过 <b>{{ statusCounts.SCREENED || 0 }}</b></span>
        <span class="hp-chip warn">面试中 <b>{{ statusCounts.INTERVIEW || 0 }}</b></span>
        <span class="hp-chip ok">已发 Offer <b>{{ statusCounts.OFFER || 0 }}</b></span>
      </div>
    </div>

    <div class="boss-card" style="padding: 18px 22px">
      <!-- 筛选条 -->
      <div class="filter-bar">
        <el-select v-model="filters.jobId" placeholder="筛选投递岗位" clearable style="width: 260px" @change="loadApps">
          <el-option v-for="j in myJobs" :key="j.job.id" :value="j.job.id" :label="j.job.title" />
        </el-select>
        <el-select v-model="filters.status" style="width: 140px" @change="loadApps">
          <el-option value="ALL" label="全部状态" />
          <el-option value="PENDING" label="待筛选" />
          <el-option value="SCREENED" label="初筛通过" />
          <el-option value="INTERVIEW" label="邀请面试" />
          <el-option value="OFFER" label="已录用 Offer" />
          <el-option value="REJECTED" label="不合适" />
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
              <div>
                <div class="ca-name-row">
                  <strong>{{ row.candidateName }}</strong>
                  <span class="tag-pill teal">{{ row.degreeName }}</span>
                  <span class="tag-pill">{{ row.schoolName }} · {{ row.major }}</span>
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

          <div v-if="row.status === 'INTERVIEW' && row.interviewTime" class="ca-interview-bar">
            面试安排：<b>{{ row.interviewTime }}</b> · {{ row.interviewLocation }}
            <span v-if="row.interviewNote">（{{ row.interviewNote }}）</span>
          </div>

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
              @click="quickAdvance(row, 'OFFER')"
            >录用发 Offer</el-button>
            <el-button
              v-if="row.status !== 'REJECTED' && row.status !== 'OFFER'"
              type="danger"
              plain
              size="small"
              @click="quickAdvance(row, 'REJECTED')"
            >标记不合适</el-button>
          </div>
        </div>
      </div>
    </div>

    <!-- 面试邀约弹窗 -->
    <el-dialog v-model="interviewModal" title="发送面试邀请" width="500px">
      <el-form :model="interviewForm" label-position="top">
        <el-form-item label="面试时间" required>
          <el-input v-model="interviewForm.interviewTime" placeholder="例如：2026-12-10 14:30" />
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

    <!-- 候选人画像抽屉 -->
    <el-drawer v-model="profileDrawer" title="候选人完整人才画像" size="600px">
      <template v-if="activeProfile">
        <h3 style="margin: 0 0 6px">{{ activeProfile.resume.candidateName }} · {{ activeProfile.resume.highestDegreeName }}</h3>
        <p style="font-size: 13px; color: var(--text-secondary)">
          意向：{{ activeProfile.resume.expectedPosition }} | {{ activeProfile.resume.expectedCity }} |
          {{ activeProfile.resume.expectedSalaryMin }}-{{ activeProfile.resume.expectedSalaryMax }}K
        </p>
        <p style="font-size: 13px; color: #4b5563">{{ activeProfile.resume.profileSummary }}</p>
        <el-divider />
        <h4>标准技能（{{ activeProfile.skills?.length || 0 }}）</h4>
        <div style="display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 14px">
          <el-tag v-for="s in activeProfile.skills" :key="s.id" size="small">{{ s.normalizedName }} · {{ s.proficiency }}</el-tag>
        </div>
        <h4>教育经历</h4>
        <div v-for="e in activeProfile.educations" :key="e.id" class="p-block">
          <b>{{ e.schoolName }} · {{ e.major }}（{{ e.degreeName }}）</b>
          <div style="font-size: 12px; color: var(--text-muted)">{{ e.startDate }} ~ {{ e.endDate }} {{ e.gpaOrRank }}</div>
        </div>
        <h4>实习/工作经历</h4>
        <div v-for="ex in activeProfile.experiences" :key="ex.id" class="p-block">
          <b>{{ ex.companyName }} · {{ ex.jobTitle }}</b>
          <div style="font-size: 12.5px; color: #4b5563; margin-top: 4px">{{ ex.description }}</div>
        </div>
        <h4>项目经历</h4>
        <div v-for="p in activeProfile.projects" :key="p.id" class="p-block">
          <b>{{ p.projectName }}</b>（{{ p.techStack }}）
          <div style="font-size: 12.5px; color: #4b5563; margin-top: 4px">{{ p.description }}</div>
          <div v-if="p.achievements" style="font-size: 12px; color: #d97706; margin-top: 3px">成果：{{ p.achievements }}</div>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import http from '../api/request'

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

const interviewModal = ref(false)
const interviewTarget = ref(null)
const interviewForm = reactive({
  interviewTime: '2026-12-10 14:30',
  interviewLocation: '腾讯会议 628-991-304（一面技术面）',
  interviewNote: '请提前 5 分钟入会，准备介绍核心项目经历。'
})

const profileDrawer = ref(false)
const activeProfile = ref(null)

function statusLabel(st) {
  return { PENDING: '待筛选', SCREENED: '初筛通过', INTERVIEW: '邀请面试', OFFER: '已发 Offer', REJECTED: '不合适' }[st] || st
}
function statusType(st) {
  return { PENDING: 'info', SCREENED: 'primary', INTERVIEW: 'warning', OFFER: 'success', REJECTED: 'danger' }[st] || 'info'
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

async function quickAdvance(row, status) {
  await http.patch(`/applications/${row.id}/status`, { status })
  ElMessage.success(`已将 ${row.candidateName} 状态更新为「${statusLabel(status)}」`)
  await loadApps()
}

function openInterviewModal(row) {
  interviewTarget.value = row
  interviewForm.interviewTime = row.interviewTime || '2026-12-10 14:30'
  interviewForm.interviewLocation = row.interviewLocation || '腾讯会议 628-991-304（技术初面）'
  interviewForm.interviewNote = row.interviewNote || '请提前 5 分钟入会，重点交流简历核心项目。'
  interviewModal.value = true
}

async function submitInterview() {
  if (!interviewTarget.value) return
  submitting.value = true
  try {
    await http.patch(`/applications/${interviewTarget.value.id}/status`, {
      status: 'INTERVIEW',
      interviewTime: interviewForm.interviewTime,
      interviewLocation: interviewForm.interviewLocation,
      interviewNote: interviewForm.interviewNote
    })
    ElMessage.success('面试邀请已发出并同步至学生端时间线')
    interviewModal.value = false
    await loadApps()
  } finally {
    submitting.value = false
  }
}

async function openProfile(resumeId) {
  profileDrawer.value = true
  activeProfile.value = await http.get(`/resumes/${resumeId}/profile`)
}

onMounted(init)
</script>

<style scoped>
.hra-head {
  padding: 18px 24px;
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
.ca-actions {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid #f1f4f7;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.p-block {
  padding: 10px 12px;
  background: #f9fafb;
  border-left: 3px solid var(--brand-primary);
  border-radius: 0 8px 8px 0;
  margin-bottom: 10px;
  font-size: 13px;
}
</style>
