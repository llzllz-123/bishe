<template>
  <div class="page-container">
    <div class="app-head boss-card">
      <div>
        <h2 style="margin: 0 0 4px; font-size: 19px">我的投递进度、面试日程与职位收藏</h2>
        <p style="margin: 0; font-size: 13px; color: var(--text-muted)">
          实时跟踪投递状态流转（待筛选 → 初筛通过 → 邀请面试 → 录用），支持在线确认面试或申请改期。
        </p>
      </div>
      <div class="stat-pills">
        <span class="sp-chip">待筛选 <b>{{ statusCounts.PENDING || 0 }}</b></span>
        <span class="sp-chip teal">初筛通过 <b>{{ statusCounts.SCREENED || 0 }}</b></span>
        <span class="sp-chip warn">邀请面试 <b>{{ statusCounts.INTERVIEW || 0 }}</b></span>
        <span class="sp-chip ok">录用 Offer <b>{{ statusCounts.OFFER || 0 }}</b></span>
      </div>
    </div>

    <div class="boss-card" style="padding: 18px 22px">
      <el-tabs v-model="activeTab">
        <!-- Tab 1: 投递与面试跟踪 -->
        <el-tab-pane :label="`我的投递记录 (${applications.length})`" name="apps">
          <el-skeleton v-if="loading" :rows="6" animated />
          <el-empty v-else-if="!applications.length" description="还没有投递记录，去职位广场或智能推荐投递心仪岗位吧">
            <el-button type="primary" @click="router.push('/recommendations')">查看智能推荐</el-button>
          </el-empty>

          <div v-else class="app-list">
            <div v-for="app in applications" :key="app.id" class="app-card">
              <div class="ac-top">
                <div>
                  <div class="ac-title-row">
                    <strong class="ac-job">{{ app.jobTitle }}</strong>
                    <span class="salary-text">{{ app.salaryRange }}</span>
                    <el-tag :type="statusType(app.status)" size="small" effect="dark">{{ statusLabel(app.status) }}</el-tag>
                    <span class="tag-pill teal" v-if="app.matchScoreSnapshot != null">
                      投递匹配快照 {{ Number(app.matchScoreSnapshot).toFixed(1) }} 分
                    </span>
                  </div>
                  <div class="ac-meta">
                    {{ app.companyName }} · {{ app.jobCity }} · 投递简历：《{{ app.resumeTitle }}》 · 投递时间：{{ app.createdAt }}
                  </div>
                </div>
                <div class="ac-actions">
                  <el-button
                    size="small"
                    plain
                    @click="router.push({ path: '/resume-advice', query: { resumeId: app.resumeId, jobId: app.jobId } })"
                  >查看 STAR 面试准备建议</el-button>
                </div>
              </div>

              <!-- 面试邀请专属卡片 -->
              <div v-if="app.status === 'INTERVIEW'" class="interview-banner">
                <div class="ib-left">
                  <div class="ib-title">📩 收到企业面试邀请</div>
                  <div class="ib-info">
                    <span><b>面试时间：</b>{{ app.interviewTime || '待通知' }}</span>
                    <span><b>地点 / 会议链接：</b>{{ app.interviewLocation || '线上视频面试' }}</span>
                    <span v-if="app.interviewNote"><b>面试说明：</b>{{ app.interviewNote }}</span>
                  </div>
                </div>
                <div class="ib-right">
                  <el-tag v-if="app.studentConfirmStatus === 'CONFIRMED'" type="success" effect="dark">
                    ✓ 已确认准时参加
                  </el-tag>
                  <el-tag v-else-if="app.studentConfirmStatus === 'RESCHEDULE'" type="warning" effect="dark">
                    ⏱ 已提交改期申请
                  </el-tag>
                  <template v-else>
                    <el-button type="success" size="small" @click="confirmInterview(app, 'CONFIRMED')">
                      确认参加面试
                    </el-button>
                    <el-button type="warning" plain size="small" @click="openReschedule(app)">
                      申请改期
                    </el-button>
                  </template>
                </div>
              </div>

              <!-- 状态流转时间线 -->
              <div class="timeline-box" v-if="app.timeline?.length">
                <div class="tb-head">状态流转时间线</div>
                <el-timeline>
                  <el-timeline-item
                    v-for="(ev, idx) in app.timeline"
                    :key="idx"
                    :timestamp="ev.time"
                    :type="idx === app.timeline.length - 1 ? 'primary' : 'info'"
                    placement="top"
                  >
                    <div class="tl-line">
                      <strong>{{ ev.actor }}</strong>：{{ ev.note }}
                    </div>
                  </el-timeline-item>
                </el-timeline>
              </div>
            </div>
          </div>
        </el-tab-pane>

        <!-- Tab 2: 收藏职位 -->
        <el-tab-pane :label="`我的职位收藏 (${favorites.length})`" name="favs">
          <el-empty v-if="!favorites.length" description="暂无收藏职位，可在职位广场或智能推荐中点击收藏">
            <el-button type="primary" @click="router.push('/')">逛逛职位广场</el-button>
          </el-empty>
          <div v-else class="fav-grid">
            <div v-for="fav in favorites" :key="fav.jobDetail.job.id" class="fav-card">
              <div class="fc-head">
                <strong>{{ fav.jobDetail.job.title }}</strong>
                <span class="salary-text">{{ fav.jobDetail.job.salaryMin }}-{{ fav.jobDetail.job.salaryMax }}K</span>
              </div>
              <div class="fc-meta">
                {{ fav.jobDetail.company?.name }} · {{ fav.jobDetail.job.city }} · {{ fav.jobDetail.job.degreeName }} · {{ fav.jobDetail.job.expLabel }}
              </div>
              <div class="fc-tags">
                <span v-for="s in (fav.jobDetail.requiredSkills || []).slice(0, 5)" :key="s.id" class="tag-pill teal">
                  {{ s.normalizedName }}
                </span>
              </div>
              <div class="fc-foot">
                <el-button
                  v-if="!fav.applied"
                  type="primary"
                  size="small"
                  @click="quickApply(fav.jobDetail.job.id)"
                >一键投递简历</el-button>
                <el-tag v-else type="success" size="small">已投递</el-tag>
                <el-button
                  size="small"
                  plain
                  @click="router.push({ path: '/resume-advice', query: { jobId: fav.jobDetail.job.id } })"
                >STAR 优化</el-button>
                <el-button link type="danger" size="small" @click="removeFav(fav.jobDetail.job.id)">
                  取消收藏
                </el-button>
              </div>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- 申请改期弹窗 -->
    <el-dialog v-model="rescheduleDialog" title="申请调整面试时间" width="440px">
      <el-input
        v-model="rescheduleNote"
        type="textarea"
        :rows="3"
        placeholder="请说明期望改期的时间段或原因（如：周三下午有毕业设计答辩，希望调整至周四上午）"
      />
      <template #footer>
        <el-button @click="rescheduleDialog = false">取消</el-button>
        <el-button type="primary" @click="submitReschedule">提交改期申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import http from '../api/request'

const router = useRouter()
const activeTab = ref('apps')
const loading = ref(false)
const applications = ref([])
const favorites = ref([])
const statusCounts = ref({})

const rescheduleDialog = ref(false)
const rescheduleTarget = ref(null)
const rescheduleNote = ref('')

function statusLabel(st) {
  return {
    PENDING: '待筛选',
    SCREENED: '初筛通过',
    INTERVIEW: '邀请面试',
    OFFER: '已录用 Offer',
    REJECTED: '暂不合适'
  }[st] || st
}

function statusType(st) {
  return {
    PENDING: 'info',
    SCREENED: 'primary',
    INTERVIEW: 'warning',
    OFFER: 'success',
    REJECTED: 'danger'
  }[st] || 'info'
}

async function loadData() {
  loading.value = true
  try {
    const res = await http.get('/applications/mine')
    applications.value = res.applications || []
    favorites.value = res.favorites || []
    statusCounts.value = res.statusCounts || {}
  } finally {
    loading.value = false
  }
}

async function confirmInterview(app, status, note = '') {
  await http.post(`/applications/${app.id}/confirm-interview`, { confirmStatus: status, note })
  ElMessage.success(status === 'CONFIRMED' ? '已确认准时参加面试' : '改期申请已发送给 HR')
  await loadData()
}

function openReschedule(app) {
  rescheduleTarget.value = app
  rescheduleNote.value = ''
  rescheduleDialog.value = true
}

async function submitReschedule() {
  if (!rescheduleTarget.value) return
  await confirmInterview(rescheduleTarget.value, 'RESCHEDULE', rescheduleNote.value)
  rescheduleDialog.value = false
}

async function quickApply(jobId) {
  await http.post('/applications', { jobId })
  ElMessage.success('简历投递成功，已记录匹配分快照！')
  await loadData()
}

async function removeFav(jobId) {
  await http.post(`/jobs/${jobId}/behavior`, { action: 'FAVORITE' })
  ElMessage.success('已取消收藏')
  await loadData()
}

onMounted(loadData)
</script>

<style scoped>
.app-head {
  padding: 18px 24px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  margin-bottom: 16px;
}
.stat-pills {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.sp-chip {
  padding: 6px 12px;
  border-radius: 8px;
  background: #f3f5f8;
  font-size: 13px;
  color: var(--text-secondary);
}
.sp-chip.teal { background: #e6f9f8; color: #008a8a; }
.sp-chip.warn { background: #fffbeb; color: #b45309; }
.sp-chip.ok { background: #ecfdf5; color: #047857; }
.app-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.app-card {
  border: 1px solid var(--border-light);
  border-radius: 12px;
  padding: 16px 18px;
  background: #fff;
}
.ac-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  flex-wrap: wrap;
}
.ac-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.ac-job {
  font-size: 16px;
  color: var(--text-main);
}
.ac-meta {
  font-size: 12.5px;
  color: var(--text-muted);
  margin-top: 6px;
}
.interview-banner {
  margin-top: 12px;
  padding: 12px 16px;
  border-radius: 10px;
  background: linear-gradient(135deg, #fffbeb 0%, #fef3c7 100%);
  border: 1px solid #fcd34d;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.ib-title {
  font-size: 14px;
  font-weight: 700;
  color: #92400e;
  margin-bottom: 4px;
}
.ib-info {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 13px;
  color: #78350f;
}
.ib-right {
  display: flex;
  align-items: center;
  gap: 8px;
}
.timeline-box {
  margin-top: 14px;
  padding: 12px 14px 4px;
  background: #f9fbfc;
  border-radius: 8px;
  border: 1px solid #edf2f7;
}
.tb-head {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 10px;
}
.tl-line {
  font-size: 13px;
  color: #374151;
}
.fav-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: 14px;
}
.fav-card {
  border: 1px solid var(--border-light);
  border-radius: 10px;
  padding: 14px 16px;
  background: #fff;
}
.fc-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 15px;
}
.fc-meta {
  font-size: 12.5px;
  color: var(--text-muted);
  margin-top: 6px;
}
.fc-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}
.fc-foot {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid #f1f4f7;
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
