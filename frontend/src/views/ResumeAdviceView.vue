<template>
  <div class="page-container">
    <!-- 顶部选择目标岗位与操作栏 -->
    <div class="advice-toolbar boss-card">
      <div class="at-head">
        <div>
          <h2 style="margin: 0 0 4px; font-size: 19px">面向目标岗位的简历完善建议（STAR 法则）</h2>
          <p style="margin: 0; font-size: 13px; color: var(--text-muted)">
            对照任意目标岗位 JD，精准定位缺失核心技能与高频关键词，并基于你的真实项目生成防幻觉 STAR 改写对比。
          </p>
        </div>
        <el-button plain @click="historyDrawer = true">
          历史优化记录（{{ historyList.length }}）
        </el-button>
      </div>

      <div class="at-controls">
        <div class="ac-field">
          <span class="ac-lbl">选择简历</span>
          <el-select v-model="selectedResumeId" placeholder="请选择简历" style="width: 240px" @change="loadHistory">
            <el-option
              v-for="r in resumes"
              :key="r.id"
              :value="r.id"
              :label="(r.isDefault ? '【默认】' : '') + r.title"
            />
          </el-select>
        </div>
        <div class="ac-field" style="flex: 1; min-width: 240px">
          <span class="ac-lbl">目标岗位</span>
          <el-select
            v-model="selectedJobId"
            filterable
            remote
            reserve-keyword
            :remote-method="searchJobsRemote"
            :loading="jobsSearching"
            placeholder="输入关键词实时搜索目标岗位 JD..."
            style="width: 100%"
          >
            <el-option
              v-for="j in jobs"
              :key="j.job.id"
              :value="j.job.id"
              :label="`${j.job.title} · ${j.company?.shortName || ''}（${j.job.city} ${j.job.salaryMin}-${j.job.salaryMax}K）`"
            />
          </el-select>
        </div>
        <el-button type="primary" :loading="generating" @click="generate(false)">
          生成 AI 简历优化建议
        </el-button>
        <el-button v-if="advice" plain :loading="generating" @click="generate(true)">
          强制重新生成
        </el-button>
      </div>
    </div>

    <el-skeleton v-if="generating" :rows="10" animated />

    <el-empty
      v-else-if="!advice"
      description="请选择你的简历与目标岗位，点击「生成 AI 简历优化建议」获取关键词缺口与 STAR 改写卡片"
    >
      <el-button type="primary" :disabled="!selectedResumeId || !selectedJobId" @click="generate(false)">
        立即生成优化建议
      </el-button>
    </el-empty>

    <template v-else>
      <!-- 匹配摘要与模型状态条 -->
      <div class="summary-strip boss-card">
        <div class="ss-left">
          <div class="ss-job">
            目标岗位：<strong>{{ advice.jobTitle }}</strong>
            <span class="ss-co">{{ advice.companyName }} · {{ advice.jobCity }} · {{ advice.salaryRange }}</span>
          </div>
          <div class="ss-metrics" v-if="advice.matchSummary">
            <span class="tag-pill teal">当前匹配分 {{ advice.matchSummary.totalScore.toFixed(1) }}</span>
            <span class="tag-pill">技能分 {{ advice.matchSummary.skillScore.toFixed(1) }}</span>
            <span class="tag-pill">命中技能 {{ advice.matchSummary.matchedSkills?.length || 0 }} 项</span>
            <span class="tag-pill orange">缺失必需 {{ advice.matchSummary.missingRequiredSkills?.length || 0 }} 项</span>
          </div>
        </div>
        <div class="ss-right">
          <el-tag :type="advice.degraded ? 'warning' : 'success'" effect="light">
            {{ advice.degraded ? '降级规则模式：' : 'AI 模型：' }}{{ advice.aiModel }}
          </el-tag>
          <el-tag :type="advice.cacheHit ? 'success' : 'info'" effect="plain">
            {{ advice.cacheHit ? '已命中持久化缓存（零额外 Token）' : '实时生成并已保存' }}
          </el-tag>
          <span v-if="advice.updatedAt" class="ss-time">更新于 {{ advice.updatedAt }}</span>
        </div>
      </div>

      <!-- 差距诊断 + 整体投递策略 -->
      <div class="two-col">
        <div class="boss-card pad-card">
          <h3 class="section-title">技能与经历差距诊断</h3>
          <p class="prose-text">{{ advice.skillGapAnalysis }}</p>
        </div>
        <div class="boss-card pad-card">
          <h3 class="section-title">整体投递与简历结构优化建议</h3>
          <pre class="prose-pre">{{ advice.overallAdvice }}</pre>
        </div>
      </div>

      <!-- 缺失核心技能与高频关键词清单 -->
      <div class="boss-card pad-card" style="margin-bottom: 18px">
        <h3 class="section-title">缺失核心技能与高频 JD 关键词补充清单（{{ advice.missingKeywords?.length || 0 }} 项）</h3>
        <el-empty v-if="!advice.missingKeywords?.length" description="核心技能覆盖全面，无明显高频关键词缺失" :image-size="48" />
        <div v-else class="table-scroll-wrap">
          <el-table :data="advice.missingKeywords" stripe>
          <el-table-column label="关键词 / 技能" width="170">
            <template #default="{ row }">
              <strong style="color: var(--text-main)">{{ row.keyword }}</strong>
            </template>
          </el-table-column>
          <el-table-column label="优先级" width="110">
            <template #default="{ row }">
              <el-tag :type="row.priority === 'HIGH' ? 'danger' : 'warning'" size="small" effect="light">
                {{ row.priority === 'HIGH' ? '高优先·核心' : '中优先·加分' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="suggestedSection" label="建议补充位置" width="170" />
          <el-table-column prop="reason" label="缺口说明与补充方向" min-width="260" />
        </el-table>
        </div>
      </div>

      <!-- 项目经历 STAR 法则改写对比（Diff 卡片） -->
      <div class="boss-card pad-card">
        <div class="star-header">
          <h3 class="section-title" style="margin: 0">项目经历 STAR 法则改写对比（Diff 卡片）</h3>
          <el-tag type="success" effect="plain">防幻觉约束：绝不编造经历，缺失指标以显式占位符提示据实填写</el-tag>
        </div>

        <el-empty v-if="!advice.starRewrites?.length" description="简历暂无项目或实习经历，补充项目后可生成 STAR 改写对比" :image-size="56" />

        <div v-for="(rw, idx) in advice.starRewrites" :key="idx" class="star-card">
          <div class="sc-top">
            <div class="sc-name">
              <span class="sc-idx">项目 {{ idx + 1 }}</span>
              <strong>{{ rw.projectName }}</strong>
            </div>
            <div style="display: flex; gap: 8px; flex-wrap: wrap">
              <el-button
                v-if="auth.role === 'STUDENT'"
                size="small"
                type="success"
                plain
                :loading="applyingIdx === idx"
                @click="applyStarToResume(rw, idx)"
              >
                一键回写到简历项目
              </el-button>
              <el-button size="small" type="primary" plain @click="copyText(rw.rewrittenText)">
                复制 STAR 润色文案
              </el-button>
            </div>
          </div>

          <!-- Before / After 左右对比 -->
          <div class="diff-grid">
            <div class="diff-pane before">
              <div class="dp-badge before">原简历描述（Before）</div>
              <div class="dp-body">{{ rw.originalText || '（原文描述较简略）' }}</div>
            </div>
            <div class="diff-pane after">
              <div class="dp-badge after">STAR 润色建议（After）</div>
              <div class="dp-body" v-html="highlightPlaceholders(rw.rewrittenText)"></div>
            </div>
          </div>

          <!-- S / T / A / R 四要素拆解 -->
          <div class="star-four">
            <div class="sf-item">
              <span class="sf-k">S · 背景</span>
              <span class="sf-v">{{ rw.situation }}</span>
            </div>
            <div class="sf-item">
              <span class="sf-k">T · 任务</span>
              <span class="sf-v">{{ rw.task }}</span>
            </div>
            <div class="sf-item">
              <span class="sf-k">A · 行动</span>
              <span class="sf-v">{{ rw.action }}</span>
            </div>
            <div class="sf-item">
              <span class="sf-k">R · 成果</span>
              <span class="sf-v" v-html="highlightPlaceholders(rw.result)"></span>
            </div>
          </div>

          <!-- 量化占位符提醒 + 优化亮点 -->
          <div class="sc-notes">
            <div v-if="rw.placeholdersToFill?.length" class="note-line">
              <span class="nl-lbl warn">待你据实补充的数据：</span>
              <el-tag v-for="(p, pi) in rw.placeholdersToFill" :key="pi" type="warning" size="small" effect="light">
                {{ p }}
              </el-tag>
            </div>
            <div v-if="rw.improvementPoints?.length" class="note-line">
              <span class="nl-lbl ok">本次改写优化点：</span>
              <el-tag v-for="(pt, pti) in rw.improvementPoints" :key="pti" type="success" size="small" effect="plain">
                ✓ {{ pt }}
              </el-tag>
            </div>
          </div>
        </div>
      </div>
    </template>

    <!-- 历史优化建议抽屉 -->
    <el-drawer v-model="historyDrawer" title="已保存的简历优化建议历史" size="min(460px, 94vw)">
      <el-empty v-if="!historyList.length" description="暂无保存记录" />
      <div v-else class="hist-list">
        <div
          v-for="h in historyList"
          :key="h.id"
          class="hist-item"
          @click="loadFromHistory(h)"
        >
          <div class="hi-top">
            <strong>{{ h.jobTitle || '目标岗位 #' + h.jobId }}</strong>
            <el-tag size="small" :type="h.degraded ? 'warning' : 'success'">{{ h.aiModel }}</el-tag>
          </div>
          <div class="hi-meta">{{ h.companyName }} · {{ h.jobCity }} · {{ h.salaryRange }}</div>
          <div class="hi-foot">
            <span>缺失关键词 {{ h.missingKeywords?.length || 0 }} 项 · STAR 改写 {{ h.starRewrites?.length || 0 }} 条</span>
            <span>{{ h.updatedAt }}</span>
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../api/request'
import { useAuthStore } from '../stores/auth'

const route = useRoute()
const auth = useAuthStore()

const resumes = ref([])
const jobs = ref([])
const jobsSearching = ref(false)
const selectedResumeId = ref(null)
const selectedJobId = ref(null)
const generating = ref(false)
const applyingIdx = ref(-1)
const advice = ref(null)
const historyList = ref([])
const historyDrawer = ref(false)

function escapeHtml(str) {
  return (str || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
}

function highlightPlaceholders(text) {
  const safe = escapeHtml(text).replace(/\n/g, '<br/>')
  return safe.replace(/(\[[^\]]+\]|【请补充[^】]*】)/g, '<span class="ph-mark">$1</span>')
}

async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text || '')
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.warning('浏览器限制自动复制，请手动选中复制')
  }
}

async function init() {
  let rList = await http.get('/resumes/mine')
  if ((!rList || rList.length === 0) && auth.role === 'ADMIN') {
    const pool = await http.get('/hr/candidates/search')
    rList = (pool.items || []).map((c) => ({
      id: c.resumeId,
      title: `${c.candidateName} - ${c.title}`,
      isDefault: 0
    }))
  }
  resumes.value = rList || []
  const jobResp = await http.get('/jobs', { params: { page: 1, size: 100 } })
  jobs.value = jobResp.records || []

  if (resumes.value.length > 0) {
    const qResume = Number(route.query.resumeId)
    const hitR = resumes.value.find((r) => r.id === qResume)
    selectedResumeId.value = hitR ? hitR.id : resumes.value[0].id
  }
  const qJob = Number(route.query.jobId)
  if (qJob) {
    let hitJ = jobs.value.find((j) => j.job.id === qJob)
    if (!hitJ) {
      try {
        const fetched = await http.get(`/jobs/${qJob}`, { silentError: true })
        if (fetched?.job?.id) {
          jobs.value.unshift(fetched)
          hitJ = fetched
        }
      } catch {
        // Ignore if job not found
      }
    }
    selectedJobId.value = hitJ ? hitJ.job.id : (jobs.value[0]?.job.id || null)
  } else if (jobs.value.length > 0) {
    selectedJobId.value = jobs.value[0].job.id
  }

  await loadHistory()

  // If navigated with explicit jobId query, auto-generate or load cached advice
  if (route.query.jobId && selectedResumeId.value && selectedJobId.value) {
    await generate(false)
  } else if (historyList.value.length > 0) {
    advice.value = historyList.value[0]
    selectedJobId.value = advice.value.jobId
  }
}

async function loadHistory() {
  if (!selectedResumeId.value) return
  historyList.value = await http.get('/advice/history', {
    params: { resumeId: selectedResumeId.value }
  })
}

async function generate(forceRefresh = false) {
  if (!selectedResumeId.value || !selectedJobId.value) {
    return ElMessage.warning('请先选择简历和目标岗位')
  }
  generating.value = true
  try {
    advice.value = await http.post('/advice/generate', {
      resumeId: selectedResumeId.value,
      jobId: selectedJobId.value,
      forceRefresh
    })
    ElMessage.success(advice.value.cacheHit ? '已加载已缓存的优化建议' : '已生成最新 STAR 简历完善建议')
    await loadHistory()
  } finally {
    generating.value = false
  }
}

async function searchJobsRemote(query) {
  jobsSearching.value = true
  try {
    const resp = await http.get('/jobs', { params: { keyword: query || '', page: 1, size: 50 } })
    jobs.value = resp.records || []
  } finally {
    jobsSearching.value = false
  }
}

async function applyStarToResume(rw, idx) {
  if (!selectedResumeId.value) return
  if (rw.placeholdersToFill?.length) {
    try {
      await ElMessageBox.confirm(
        '该润色文案包含待据实补充的量化占位符，回写后建议前往「人才画像 → 编辑简历」替换为你的真实数据。确认立即回写到简历吗？',
        '确认应用 STAR 改写',
        { type: 'info', confirmButtonText: '确认回写', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
  }
  applyingIdx.value = idx
  try {
    const p = await http.get(`/resumes/${selectedResumeId.value}/profile`)
    const projects = (p.projects || []).map((pr) => ({ ...pr }))
    const target = projects.find((pr) => pr.projectName && rw.projectName && pr.projectName.includes(rw.projectName))
      || projects[idx]
      || projects[0]
    if (target) {
      target.description = rw.rewrittenText || target.description
      if (rw.result) target.achievements = rw.result
    } else {
      projects.push({
        projectName: rw.projectName || '核心项目经历',
        roleName: '核心开发者',
        techStack: '',
        description: rw.rewrittenText || '',
        achievements: rw.result || ''
      })
    }
    const payload = {
      title: p.resume.title,
      candidateName: p.resume.candidateName,
      gender: p.resume.gender,
      age: p.resume.age,
      phone: p.resume.phone,
      email: p.resume.email,
      currentCity: p.resume.currentCity,
      highestDegreeLevel: p.resume.highestDegreeLevel,
      highestDegreeName: p.resume.highestDegreeName,
      graduationYear: p.resume.graduationYear,
      totalExpYears: p.resume.totalExpYears,
      expectedPosition: p.resume.expectedPosition,
      expectedCity: p.resume.expectedCity,
      expectedSalaryMin: p.resume.expectedSalaryMin,
      expectedSalaryMax: p.resume.expectedSalaryMax,
      jobType: p.resume.jobType,
      selfSummary: p.resume.selfSummary,
      profileSummary: p.resume.profileSummary,
      certificates: p.certificates || [],
      semanticTags: p.semanticTags || [],
      educations: p.educations || [],
      experiences: p.experiences || [],
      projects,
      skills: (p.skills || []).map((s) => ({
        rawName: s.rawName || s.normalizedName,
        normalizedName: s.normalizedName,
        proficiency: s.proficiency || '熟悉'
      }))
    }
    await http.put(`/resumes/${selectedResumeId.value}`, payload)
    ElMessage.success(`已将「${rw.projectName}」STAR 改写回写至简历并自动刷新推荐向量！`)
  } finally {
    applyingIdx.value = -1
  }
}

function loadFromHistory(h) {
  advice.value = h
  selectedResumeId.value = h.resumeId
  selectedJobId.value = h.jobId
  historyDrawer.value = false
}

onMounted(init)
</script>

<style scoped>
.advice-toolbar {
  padding: 18px 22px;
  margin-bottom: 16px;
}
.at-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}
.at-controls {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.ac-field {
  display: flex;
  align-items: center;
  gap: 8px;
}
.ac-lbl {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  white-space: nowrap;
}
.summary-strip {
  padding: 16px 22px;
  margin-bottom: 16px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  background: linear-gradient(135deg, #ffffff 65%, #ebfbfa 100%);
}
.ss-job {
  font-size: 15px;
  color: var(--text-main);
}
.ss-co {
  font-size: 13px;
  color: var(--text-muted);
  margin-left: 8px;
}
.ss-metrics {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}
.ss-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.ss-time {
  font-size: 12px;
  color: var(--text-muted);
}
.two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-bottom: 18px;
}
.pad-card {
  padding: 20px 22px;
}
.prose-text {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.75;
  color: #374151;
}
.prose-pre {
  margin: 0;
  white-space: pre-wrap;
  font-family: inherit;
  font-size: 13.5px;
  line-height: 1.75;
  color: #374151;
}
.star-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}
.star-card {
  border: 1px solid #dfecec;
  border-radius: 12px;
  padding: 16px 18px;
  margin-bottom: 16px;
  background: #fcfefe;
}
.star-card:last-child {
  margin-bottom: 0;
}
.sc-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.sc-name {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
}
.sc-idx {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--brand-primary);
  color: #fff;
  font-weight: 600;
}
.diff-grid {
  display: grid;
  grid-template-columns: 1fr 1.15fr;
  gap: 14px;
  margin-bottom: 14px;
}
.diff-pane {
  border-radius: 10px;
  padding: 12px 14px;
  border: 1px solid var(--border-light);
}
.diff-pane.before {
  background: #f8fafc;
}
.diff-pane.after {
  background: #f0fbfa;
  border-color: #bfe9e8;
}
.dp-badge {
  display: inline-block;
  font-size: 11.5px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 4px;
  margin-bottom: 8px;
}
.dp-badge.before {
  background: #e5e7eb;
  color: #4b5563;
}
.dp-badge.after {
  background: #00bebd;
  color: #fff;
}
.dp-body {
  font-size: 13.5px;
  line-height: 1.75;
  color: #1f2937;
  white-space: pre-wrap;
}
.dp-body :deep(.ph-mark),
.sf-v :deep(.ph-mark) {
  background: #fff3cd;
  color: #b45309;
  font-weight: 600;
  padding: 1px 5px;
  border-radius: 4px;
  border: 1px dashed #f59e0b;
}
.star-four {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
  margin-bottom: 12px;
}
.sf-item {
  background: #fff;
  border: 1px solid var(--border-light);
  border-radius: 8px;
  padding: 9px 12px;
  font-size: 12.5px;
  line-height: 1.6;
}
.sf-k {
  display: inline-block;
  font-weight: 700;
  color: var(--brand-primary-dark);
  margin-right: 6px;
}
.sf-v {
  color: #374151;
}
.sc-notes {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.note-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.nl-lbl {
  font-size: 12px;
  font-weight: 600;
}
.nl-lbl.warn {
  color: #b45309;
}
.nl-lbl.ok {
  color: #047857;
}
.hist-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.hist-item {
  padding: 12px 14px;
  border: 1px solid var(--border-light);
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.15s;
}
.hist-item:hover {
  border-color: var(--brand-primary);
  background: #f5fbfb;
}
.hi-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.hi-meta {
  font-size: 12.5px;
  color: var(--text-secondary);
  margin-top: 4px;
}
.hi-foot {
  margin-top: 8px;
  display: flex;
  justify-content: space-between;
  font-size: 11.5px;
  color: var(--text-muted);
}
@media (max-width: 960px) {
  .two-col,
  .diff-grid,
  .star-four {
    grid-template-columns: 1fr;
  }
  .at-head,
  .sc-top {
    flex-wrap: wrap;
    gap: 8px;
  }
  .ac-field {
    width: 100%;
    min-width: 0 !important;
  }
  .ac-field :deep(.el-select) {
    width: 100% !important;
  }
}
</style>
