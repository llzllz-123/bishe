<template>
  <div class="page-container">
    <!-- 核心指标条 -->
    <div class="stats-grid">
      <div class="stat-card boss-card" v-for="card in statCards" :key="card.label">
        <div class="sc-val">{{ card.value }}</div>
        <div class="sc-lbl">{{ card.label }}</div>
        <div class="sc-sub" v-if="card.sub">{{ card.sub }}</div>
      </div>
    </div>

    <div class="boss-card" style="padding: 18px 20px">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- Tab 1: ECharts 核心数据看板 -->
        <el-tab-pane label="数据看板" name="dashboard">
          <div class="dash-grid">
            <div class="dash-panel">
              <h4 class="section-title">全行业岗位分布（15 大行业 · 直招 vs 联网实时）</h4>
              <div ref="industryChartRef" class="chart-box"></div>
            </div>
            <div class="dash-panel">
              <h4 class="section-title">全行业热门紧缺技能 Top 12（必需 vs 加分）</h4>
              <div ref="skillChartRef" class="chart-box"></div>
            </div>
            <div class="dash-panel">
              <h4 class="section-title">求职招聘转化漏斗（浏览 → 收藏 → 投递 → 初筛 → 面试 → 录用）</h4>
              <div ref="funnelChartRef" class="chart-box"></div>
            </div>
            <div class="dash-panel">
              <h4 class="section-title">AI 简历解析引擎与 OCR 监控</h4>
              <div class="parse-kpi-strip" v-if="analytics.parseMonitor">
                <span>成功率 <b>{{ analytics.parseMonitor.successRate }}%</b></span>
                <span>OCR 占比 <b>{{ analytics.parseMonitor.ocrRatio }}%</b></span>
                <span>平均耗时 <b>{{ (analytics.parseMonitor.avgDurationMs / 1000).toFixed(2) }}s</b></span>
                <span>P95 耗时 <b>{{ (analytics.parseMonitor.p95DurationMs / 1000).toFixed(2) }}s</b></span>
              </div>
              <div ref="parseChartRef" class="chart-box sm"></div>
            </div>
          </div>
        </el-tab-pane>

        <!-- Tab 2: 推荐算法多策略对比评测 -->
        <el-tab-pane label="算法对比评测" name="eval">
          <div class="config-box" style="margin-bottom: 16px">
            <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px">
              <div>
                <h4 style="margin: 0 0 4px">推荐算法多策略对照评测（关键词基线 / 纯向量 / 消融 / 六维融合）</h4>
                <span style="font-size: 12.5px; color: var(--text-muted)">
                  在跨行业基准简历 × 全行业基准岗位池上实测 Precision@K、Recall@K、NDCG@K、MRR、硬约束满足率与 P95 排序耗时
                </span>
              </div>
              <div style="display: flex; gap: 10px; flex-wrap: wrap">
                <el-button type="primary" :loading="evalLoading" @click="runEvalBenchmark">
                  运行四组对照实验
                </el-button>
                <el-button v-if="evalResult" plain @click="copyEvalMarkdown">
                  导出 Markdown 报告表格
                </el-button>
              </div>
            </div>
          </div>

          <el-skeleton v-if="evalLoading" :rows="8" animated />
          <el-empty v-else-if="!evalResult" description="点击上方「运行四组对照实验」，实时计算四组算法核心指标并生成对比图">
            <el-button type="primary" @click="runEvalBenchmark">立即运行对照实验</el-button>
          </el-empty>

          <template v-else>
            <div class="eval-chart-wrap">
              <h4 class="section-title">四组策略核心指标对比（{{ evalResult.evaluatedResumes }} 份简历 × {{ evalResult.evaluatedJobs }} 个岗位）</h4>
              <div ref="evalChartRef" class="chart-box"></div>
            </div>

            <div class="table-scroll-wrap" style="margin-bottom: 18px">
              <el-table :data="evalResult.strategies" stripe border>
                <el-table-column prop="name" label="实验策略" min-width="240">
                  <template #default="{ row }">
                    <strong :style="row.code === 'OURS_SIX_DIM_HYBRID' ? 'color: var(--brand-primary-dark)' : ''">
                      {{ row.name }}
                    </strong>
                  </template>
                </el-table-column>
                <el-table-column label="Precision@5" width="115" align="center">
                  <template #default="{ row }">{{ row.precisionAt5.toFixed(4) }}</template>
                </el-table-column>
                <el-table-column label="Recall@10" width="105" align="center">
                  <template #default="{ row }">{{ row.recallAt10.toFixed(4) }}</template>
                </el-table-column>
                <el-table-column label="NDCG@5" width="95" align="center">
                  <template #default="{ row }">
                    <b :style="row.code === 'OURS_SIX_DIM_HYBRID' ? 'color:#009495' : ''">{{ row.ndcgAt5.toFixed(4) }}</b>
                  </template>
                </el-table-column>
                <el-table-column label="NDCG@10" width="100" align="center">
                  <template #default="{ row }">{{ row.ndcgAt10.toFixed(4) }}</template>
                </el-table-column>
                <el-table-column label="MRR" width="85" align="center">
                  <template #default="{ row }">{{ row.mrr.toFixed(4) }}</template>
                </el-table-column>
                <el-table-column label="约束满足率@5" width="115" align="center">
                  <template #default="{ row }">
                    <el-tag :type="row.qualifiedAt5 >= 0.9 ? 'success' : 'warning'" size="small">
                      {{ (row.qualifiedAt5 * 100).toFixed(1) }}%
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="P95耗时(ms)" width="110" align="center">
                  <template #default="{ row }">{{ row.p95LatencyMs.toFixed(2) }} ms</template>
                </el-table-column>
              </el-table>
            </div>

            <h4 class="section-title">典型跨行业简历 Top-5 推荐对比案例</h4>
            <el-collapse>
              <el-collapse-item
                v-for="rc in evalResult.resumeCases"
                :key="rc.resumeId"
                :title="`${rc.candidateName}（${rc.degreeName} · ${rc.expectedPosition}）`"
                :name="rc.resumeId"
              >
                <div class="case-grid">
                  <div v-for="st in evalResult.strategies" :key="st.code" class="case-col">
                    <div class="cc-head">{{ st.name }}</div>
                    <div
                      v-for="(item, idx) in (rc.top5ByStrategy[st.code] || [])"
                      :key="item.jobId"
                      class="cc-row"
                    >
                      <span>#{{ idx + 1 }} {{ item.title }}</span>
                      <span class="cc-tags">
                        <el-tag size="small" :type="item.relevanceGrade >= 2 ? 'success' : 'info'">rel={{ item.relevanceGrade }}</el-tag>
                        <el-tag v-if="!item.qualified" size="small" type="danger">超门槛</el-tag>
                      </span>
                    </div>
                  </div>
                </div>
              </el-collapse-item>
            </el-collapse>
          </template>
        </el-tab-pane>

        <!-- Tab 3: 岗位审核管理 -->
        <el-tab-pane label="岗位审核管理" name="jobs">
          <div class="table-scroll-wrap">
            <el-table :data="jobs" v-loading="tabLoading.jobs" stripe>
              <el-table-column prop="id" label="ID" width="65" />
              <el-table-column prop="title" label="岗位名称" min-width="220" />
              <el-table-column prop="categoryGroup" label="行业大类" width="145" />
              <el-table-column prop="city" label="城市" width="85" />
              <el-table-column label="状态" width="105">
                <template #default="{ row }">
                  <el-tag :type="jobStatusTagType(row.status)" size="small">
                    {{ formatJobStatus(row.status) }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="170">
                <template #default="{ row }">
                  <el-button link type="success" @click="reviewJob(row.id, true)">通过发布</el-button>
                  <el-button link type="danger" @click="promptRejectJob(row)">驳回</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <!-- Tab 4: 标准技能词典与别名 -->
        <el-tab-pane label="标准技能词典" name="skills">
          <div style="display: flex; flex-wrap: wrap; gap: 10px; margin-bottom: 14px">
            <el-input
              v-model="skillKw"
              placeholder="搜索标准技能名..."
              style="width: 240px; max-width: 100%"
              clearable
              @input="debouncedLoadSkills"
            />
            <el-button type="primary" @click="openSkillDialog(null)">+ 新增标准技能</el-button>
          </div>
          <div class="table-scroll-wrap">
            <el-table :data="skills" v-loading="tabLoading.skills" stripe max-height="460">
              <el-table-column prop="canonicalName" label="标准技能名" width="160" />
              <el-table-column prop="category" label="分类" width="130" />
              <el-table-column label="同义词别名" min-width="240">
                <template #default="{ row }">
                  <el-tag v-for="al in (row.aliases || []).slice(0, 8)" :key="al" size="small" effect="plain" style="margin: 2px">
                    {{ al }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="130">
                <template #default="{ row }">
                  <el-button link type="primary" @click="openSkillDialog(row)">编辑</el-button>
                  <el-button link type="danger" @click="confirmDeleteSkill(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <!-- Tab 5: 全行业联网同步中心 -->
        <el-tab-pane label="全行业联网同步中心" name="sync">
          <div class="config-box" style="margin-bottom: 16px">
            <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px; margin-bottom: 12px">
              <div>
                <h4 style="margin: 0 0 4px">合规公开全行业招聘源实时同步（V2EX 中文直招 / Remotive / Jobicy）</h4>
                <span style="font-size: 12.5px; color: var(--text-muted)">
                  自动去重入库、对齐 15 大行业 × 85 细分职能、全行业技能归一化并生成 bge-m3 向量进入推荐池
                </span>
              </div>
              <el-switch
                :model-value="configMap['sync.auto_enabled'] !== 'false'"
                active-text="每6小时自动同步"
                inactive-text="已关闭自动同步"
                @change="(v) => saveConfig('sync.auto_enabled', v ? 'true' : 'false')"
              />
            </div>

            <div class="sync-stats-row" v-if="syncOverview.sourceCounts">
              <el-tag type="info" effect="plain">企业直招 LOCAL：{{ syncOverview.sourceCounts.LOCAL ?? 0 }} 个</el-tag>
              <el-tag type="success" effect="light">V2EX 实时：{{ syncOverview.sourceCounts.V2EX ?? 0 }} 个</el-tag>
              <el-tag type="primary" effect="light">Remotive 实时：{{ syncOverview.sourceCounts.REMOTIVE ?? 0 }} 个</el-tag>
              <el-tag type="warning" effect="light">Jobicy 实时：{{ syncOverview.sourceCounts.JOBICY ?? 0 }} 个</el-tag>
              <el-tag type="success" effect="dark">联网同步累计：{{ syncOverview.onlineSyncedJobs ?? 0 }} 个</el-tag>
            </div>

            <div style="display: flex; flex-wrap: wrap; gap: 10px; align-items: center; margin-top: 12px">
              <el-select v-model="syncForm.categoryGroup" placeholder="选择同步行业大类" style="width: 190px; max-width: 100%" clearable>
                <el-option value="" label="全行业综合同步" />
                <el-option v-for="g in categoryGroups" :key="g.id" :value="g.name" :label="g.name" />
              </el-select>
              <el-input v-model="syncForm.keyword" placeholder="可选检索词（如：会计、运营、AI、HR...）" style="width: 240px; max-width: 100%" clearable />
              <el-checkbox-group v-model="syncForm.sources">
                <el-checkbox value="V2EX">V2EX 中文</el-checkbox>
                <el-checkbox value="REMOTIVE">Remotive</el-checkbox>
                <el-checkbox value="JOBICY">Jobicy</el-checkbox>
              </el-checkbox-group>
              <el-button type="primary" :loading="syncing" @click="triggerManualSync">立即联网同步</el-button>
              <el-button type="warning" plain :loading="recleaning" @click="triggerReclean">一键清洗存量联网岗位</el-button>
            </div>
          </div>

          <h4 style="margin: 14px 0 10px">最近联网同步执行日志</h4>
          <div class="table-scroll-wrap">
            <el-table :data="syncOverview.logs || []" v-loading="tabLoading.sync" stripe>
              <el-table-column prop="id" label="ID" width="60" />
              <el-table-column label="触发方式" width="105">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain">{{ triggerLabel(row.triggerType) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="同步源" min-width="170">
                <template #default="{ row }">
                  <el-tag
                    v-for="s in (row.sourcePlatform || '').split(',').filter(Boolean)"
                    :key="s"
                    size="small"
                    style="margin: 2px"
                  >{{ s }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="queryKeyword" label="检索意向" min-width="130" show-overflow-tooltip />
              <el-table-column label="抓取/新增/更新/跳过" width="160">
                <template #default="{ row }">
                  {{ row.fetchedCount }} / <b style="color:#059669">+{{ row.insertedCount }}</b> / {{ row.updatedCount }} / {{ row.skippedCount }}
                </template>
              </el-table-column>
              <el-table-column label="状态" width="85">
                <template #default="{ row }">
                  <el-tag :type="row.status === 'SUCCESS' ? 'success' : row.status === 'PARTIAL' ? 'warning' : 'danger'" size="small">
                    {{ row.status === 'SUCCESS' ? '成功' : row.status === 'PARTIAL' ? '部分' : '失败' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="耗时" width="80">
                <template #default="{ row }">{{ (row.durationMs / 1000).toFixed(2) }}s</template>
              </el-table-column>
              <el-table-column prop="message" label="执行摘要" min-width="220" show-overflow-tooltip />
            </el-table>
          </div>
        </el-tab-pane>

        <!-- Tab 6: AI 引擎运维监控与权重配置 -->
        <el-tab-pane label="AI 监控与权重配置" name="ai">
          <div class="config-box">
            <h4 style="margin: 0 0 12px">AI 引擎调度、容灾降级开关与六维推荐权重配置</h4>
            <div style="display: flex; flex-wrap: wrap; gap: 18px; align-items: center; margin-bottom: 14px">
              <div style="display: flex; align-items: center; gap: 8px; font-size: 13px">
                <span>模拟 AI 服务故障（触发规则降级）：</span>
                <el-switch
                  :model-value="configMap['ai.mock_failure'] === 'true'"
                  active-text="降级模式"
                  inactive-text="正常模式"
                  @change="(v) => saveConfig('ai.mock_failure', v ? 'true' : 'false')"
                />
              </div>
              <div style="display: flex; align-items: center; gap: 8px; font-size: 13px">
                <span>主推理模型路由：</span>
                <el-radio-group
                  :model-value="configMap['ai.provider'] || 'deepseek'"
                  size="small"
                  @change="(v) => saveConfig('ai.provider', v)"
                >
                  <el-radio-button value="deepseek">DeepSeek 优先</el-radio-button>
                  <el-radio-button value="ollama">本地 Ollama 优先</el-radio-button>
                </el-radio-group>
              </div>
            </div>

            <div class="weight-grid">
              <div v-for="w in weightKeys" :key="w.key" class="w-item">
                <span>{{ w.label }}</span>
                <el-input-number
                  v-model="weightNumbers[w.key]"
                  :min="0"
                  :max="1"
                  :step="0.05"
                  :precision="2"
                  size="small"
                  style="width: 112px"
                />
              </div>
            </div>
            <div style="display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin-top: 12px">
              <el-tag :type="Math.abs(weightSum - 1) < 0.01 ? 'success' : 'warning'" size="small">
                当前权重总和：{{ weightSum.toFixed(2) }}（后端自动按比例归一化）
              </el-tag>
              <el-button type="primary" size="small" @click="saveWeights">保存权重配置</el-button>
              <el-button size="small" plain @click="resetDefaultWeights">恢复默认权重</el-button>
            </div>
          </div>

          <h4 style="margin: 18px 0 10px">最近简历解析任务日志（已脱敏，不展示原文）</h4>
          <div class="table-scroll-wrap">
            <el-table :data="parseTasks" v-loading="tabLoading.ai" stripe>
              <el-table-column prop="id" label="任务ID" width="80" />
              <el-table-column prop="originalFilename" label="文件名" min-width="180" />
              <el-table-column prop="fileType" label="格式" width="80" />
              <el-table-column label="状态" width="120">
                <template #default="{ row }">
                  <el-tag :type="taskStatusTagType(row.status)" size="small">{{ formatTaskStatus(row.status) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="modelUsed" label="使用模型/模式" width="175" />
              <el-table-column label="OCR" width="75">
                <template #default="{ row }">{{ row.usedOcr === 1 ? '是' : '否' }}</template>
              </el-table-column>
              <el-table-column label="耗时" width="95">
                <template #default="{ row }">{{ row.durationMs ? (row.durationMs / 1000).toFixed(2) + 's' : '-' }}</template>
              </el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <!-- Tab 7: 用户权限管理 -->
        <el-tab-pane label="用户权限管理" name="users">
          <div class="table-scroll-wrap">
            <el-table :data="users" v-loading="tabLoading.users" stripe>
              <el-table-column prop="id" label="ID" width="70" />
              <el-table-column prop="username" label="用户名" width="130" />
              <el-table-column prop="realName" label="姓名" width="120" />
              <el-table-column label="角色" width="110">
                <template #default="{ row }">
                  <el-tag :type="roleTagType(row.role)" size="small" effect="plain">{{ formatRole(row.role) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="email" label="邮箱" min-width="180" />
              <el-table-column label="状态" width="95">
                <template #default="{ row }">
                  <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
                    {{ row.status === 1 ? '正常' : '已禁用' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="120">
                <template #default="{ row }">
                  <el-button
                    v-if="row.role !== 'ADMIN'"
                    link
                    :type="row.status === 1 ? 'danger' : 'success'"
                    @click="confirmToggleUser(row)"
                  >{{ row.status === 1 ? '禁用账号' : '启用账号' }}</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="skillDialog" :title="skillForm.id ? '编辑标准技能' : '新增标准技能'" width="min(460px, 92vw)">
      <el-form :model="skillForm" label-position="top">
        <el-form-item label="标准技能名">
          <el-input v-model="skillForm.canonicalName" placeholder="例如 Spring Boot" />
        </el-form-item>
        <el-form-item label="技能分类">
          <el-select v-model="skillForm.category" style="width: 100%" filterable>
            <el-option
              v-for="c in ['BACKEND','FRONTEND','DATABASE','AI_DATA','DEVOPS','MOBILE','TESTING','PRODUCT','DESIGN','ACCOUNTING','FINANCE','HR_ADMIN','OPERATION','SALES','MARKETING','HARDWARE','MANUFACTURING','SUPPLY_CHAIN','MEDICAL','EDUCATION','LAW_CONSULT','MEDIA_ARCH','GENERAL']"
              :key="c"
              :value="c"
              :label="c"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="同义词别名（逗号分隔）">
          <el-input v-model="skillForm.aliasesText" placeholder="springboot, spring-boot, ssm" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="skillDialog = false">取消</el-button>
        <el-button type="primary" @click="submitSkill">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, nextTick, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useEChart } from '../composables/useEChart'
import http from '../api/request'
import {
  formatJobStatus,
  jobStatusTagType,
  formatTaskStatus,
  taskStatusTagType,
  formatRole,
  roleTagType
} from '../constants/enums'

const activeTab = ref('dashboard')
const analytics = ref({ kpis: {}, industryDistribution: [], topDemandSkills: [], parseMonitor: {}, conversionFunnel: [] })
const jobs = ref([])
const users = ref([])
const skills = ref([])
const parseTasks = ref([])
const skillKw = ref('')
const configMap = reactive({})
const categoryGroups = ref([])
const syncOverview = ref({ sourceCounts: {}, logs: [] })
const syncing = ref(false)
const recleaning = ref(false)
const syncForm = reactive({
  categoryGroup: '',
  keyword: '',
  sources: ['V2EX', 'REMOTIVE', 'JOBICY']
})

const loadedTabs = new Set()
const tabLoading = reactive({
  jobs: false,
  skills: false,
  sync: false,
  ai: false,
  users: false
})

const evalLoading = ref(false)
const evalResult = ref(null)

const industryChartRef = ref(null)
const skillChartRef = ref(null)
const funnelChartRef = ref(null)
const parseChartRef = ref(null)
const evalChartRef = ref(null)

const industryChart = useEChart(industryChartRef)
const skillChart = useEChart(skillChartRef)
const funnelChart = useEChart(funnelChartRef)
const parseChart = useEChart(parseChartRef)
const evalChart = useEChart(evalChartRef)

const statCards = computed(() => {
  const k = analytics.value.kpis || {}
  return [
    { label: '注册用户总数', value: k.userCount ?? 0, sub: '学生 / HR / 管理员' },
    { label: '全行业在招岗位', value: k.publishedJobCount ?? 0, sub: `含联网同步 ${k.onlineSyncedJobCount ?? 0}` },
    { label: '结构化人才画像', value: k.resumeCount ?? 0, sub: '跨行业简历档案库' },
    { label: '全行业标准技能', value: k.skillCount ?? 0, sub: '15 大行业归一化库' },
    { label: 'AI 解析任务', value: k.parseTaskCount ?? 0, sub: `成功率 ${k.parseSuccessRate ?? 100}%` },
    { label: '投递 / 录用 Offer', value: `${k.applicationCount ?? 0} / ${k.offerCount ?? 0}`, sub: `面试中 ${k.interviewCount ?? 0}` }
  ]
})

const DEFAULT_WEIGHTS = {
  'match.weight.semantic': 0.35,
  'match.weight.skill': 0.35,
  'match.weight.experience': 0.15,
  'match.weight.education': 0.08,
  'match.weight.city': 0.04,
  'match.weight.salary': 0.03
}

const weightKeys = [
  { key: 'match.weight.semantic', label: '语义相似度' },
  { key: 'match.weight.skill', label: '技能匹配' },
  { key: 'match.weight.experience', label: '经历相关性' },
  { key: 'match.weight.education', label: '学历匹配' },
  { key: 'match.weight.city', label: '城市匹配' },
  { key: 'match.weight.salary', label: '薪资匹配' }
]

const weightNumbers = reactive({ ...DEFAULT_WEIGHTS })

const weightSum = computed(() =>
  weightKeys.reduce((acc, w) => acc + (Number(weightNumbers[w.key]) || 0), 0)
)

const skillDialog = ref(false)
const skillForm = reactive({ id: null, canonicalName: '', category: 'BACKEND', aliasesText: '' })
let skillSearchTimer = null

function triggerLabel(t) {
  return { SCHEDULED: '定时任务', ADMIN_MANUAL: '手动同步', RESUME_INTENT: '简历触发' }[t] || t
}

async function loadAnalytics() {
  analytics.value = (await http.get('/admin/analytics')) || {}
  loadedTabs.add('dashboard')
  await nextTick()
  if (activeTab.value === 'dashboard') {
    renderDashboardCharts()
  }
}

async function loadConfigs() {
  const cfgs = await http.get('/admin/configs')
  ;(cfgs || []).forEach((c) => {
    configMap[c.configKey] = c.configValue
    if (c.configKey in weightNumbers) {
      const n = Number(c.configValue)
      if (Number.isFinite(n)) weightNumbers[c.configKey] = n
    }
  })
}

async function loadTabData(tab, force = false) {
  if (!force && loadedTabs.has(tab)) return
  if (tab === 'dashboard') {
    await loadAnalytics()
  } else if (tab === 'jobs') {
    tabLoading.jobs = true
    try {
      jobs.value = (await http.get('/admin/jobs')) || []
      loadedTabs.add('jobs')
    } finally {
      tabLoading.jobs = false
    }
  } else if (tab === 'skills') {
    await loadSkills()
    loadedTabs.add('skills')
  } else if (tab === 'sync') {
    tabLoading.sync = true
    try {
      const [syncData, catData] = await Promise.all([
        http.get('/sync/logs'),
        categoryGroups.value.length ? Promise.resolve({ tree: categoryGroups.value }) : http.get('/categories/tree'),
        loadConfigs()
      ])
      syncOverview.value = syncData || { sourceCounts: {}, logs: [] }
      categoryGroups.value = catData.tree || []
      loadedTabs.add('sync')
    } finally {
      tabLoading.sync = false
    }
  } else if (tab === 'ai') {
    tabLoading.ai = true
    try {
      const [tList] = await Promise.all([http.get('/admin/parse-tasks'), loadConfigs()])
      parseTasks.value = tList || []
      loadedTabs.add('ai')
    } finally {
      tabLoading.ai = false
    }
  } else if (tab === 'users') {
    tabLoading.users = true
    try {
      users.value = (await http.get('/admin/users')) || []
      loadedTabs.add('users')
    } finally {
      tabLoading.users = false
    }
  }
}

async function onTabChange(tab) {
  await loadTabData(tab)
  await nextTick()
  if (tab === 'dashboard') {
    renderDashboardCharts()
  } else if (tab === 'eval' && evalResult.value) {
    renderEvalChart()
  }
}

function renderDashboardCharts() {
  const a = analytics.value || {}

  const indRows = (a.industryDistribution || []).slice(0, 15)
  industryChart.setOption({
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { top: 0, right: 8, textStyle: { fontSize: 11 } },
    grid: { left: 112, right: 16, top: 28, bottom: 24 },
    xAxis: { type: 'value', minInterval: 1 },
    yAxis: { type: 'category', data: indRows.map((r) => r.categoryGroup).reverse(), axisLabel: { fontSize: 11 } },
    series: [
      { name: '企业直招', type: 'bar', stack: 'total', data: indRows.map((r) => r.localCount).reverse(), itemStyle: { color: '#00bebd' } },
      { name: '联网实时', type: 'bar', stack: 'total', data: indRows.map((r) => r.onlineCount).reverse(), itemStyle: { color: '#6366f1' } }
    ]
  })

  const skRows = (a.topDemandSkills || []).slice(0, 12)
  skillChart.setOption({
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { top: 0, right: 8, textStyle: { fontSize: 11 } },
    grid: { left: 96, right: 16, top: 28, bottom: 24 },
    xAxis: { type: 'value', minInterval: 1 },
    yAxis: { type: 'category', data: skRows.map((r) => r.name).reverse(), axisLabel: { fontSize: 11 } },
    series: [
      { name: '必需技能', type: 'bar', stack: 'sk', data: skRows.map((r) => r.requiredCount).reverse(), itemStyle: { color: '#00a6a7' } },
      { name: '加分技能', type: 'bar', stack: 'sk', data: skRows.map((r) => r.preferredCount).reverse(), itemStyle: { color: '#f59e0b' } }
    ]
  })

  funnelChart.setOption({
    tooltip: { trigger: 'item', formatter: '{b}: {c}' },
    color: ['#00bebd', '#14b8a6', '#3b82f6', '#6366f1', '#f59e0b', '#10b981'],
    series: [
      {
        type: 'funnel',
        left: '10%',
        top: 16,
        bottom: 16,
        width: '80%',
        minSize: '18%',
        maxSize: '100%',
        sort: 'none',
        label: { show: true, position: 'inside', formatter: '{b} ({c})' },
        data: a.conversionFunnel || []
      }
    ]
  })

  const pm = a.parseMonitor || {}
  parseChart.setOption({
    tooltip: { trigger: 'item', formatter: '{b}: {c} ({d}%)' },
    legend: { bottom: 0, textStyle: { fontSize: 11 } },
    color: ['#00bebd', '#3b82f6', '#f59e0b', '#8b5cf6'],
    series: [
      {
        type: 'pie',
        radius: ['42%', '70%'],
        center: ['50%', '44%'],
        data: pm.fileTypeDistribution || []
      }
    ]
  })
}

async function runEvalBenchmark() {
  evalLoading.value = true
  try {
    evalResult.value = await http.post('/admin/eval/run')
    ElMessage.success(`对照实验完成（耗时 ${evalResult.value.totalElapsedMs}ms）`)
  } finally {
    evalLoading.value = false
  }
  if (evalResult.value) {
    await nextTick()
    renderEvalChart()
  }
}

function renderEvalChart() {
  if (!evalResult.value || !evalChartRef.value) return
  const strategies = evalResult.value.strategies || []
  const metrics = [
    { key: 'precisionAt5', label: 'Precision@5' },
    { key: 'recallAt10', label: 'Recall@10' },
    { key: 'ndcgAt5', label: 'NDCG@5' },
    { key: 'ndcgAt10', label: 'NDCG@10' },
    { key: 'mrr', label: 'MRR' },
    { key: 'qualifiedAt5', label: '约束满足率@5' }
  ]
  const palette = ['#94a3b8', '#60a5fa', '#f59e0b', '#00bebd']
  evalChart.setOption({
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { top: 0, type: 'scroll', textStyle: { fontSize: 12 } },
    grid: { left: 48, right: 20, top: 44, bottom: 28 },
    xAxis: { type: 'category', data: metrics.map((m) => m.label) },
    yAxis: { type: 'value', max: 1.0 },
    series: strategies.map((s, idx) => ({
      name: s.name,
      type: 'bar',
      barMaxWidth: 26,
      data: metrics.map((m) => Number(Number(s[m.key]).toFixed(4))),
      itemStyle: { color: palette[idx % palette.length], borderRadius: [4, 4, 0, 0] }
    }))
  })
}

async function copyEvalMarkdown() {
  try {
    await navigator.clipboard.writeText(evalResult.value?.markdownReport || '')
    ElMessage.success('已复制 Markdown 评测表格到剪贴板！')
  } catch {
    ElMessage.warning('浏览器限制自动复制')
  }
}

async function triggerManualSync() {
  if (!syncForm.sources.length) return ElMessage.warning('请至少选择一个公开招聘源')
  syncing.value = true
  try {
    const res = await http.post('/sync/manual', {
      categoryGroup: syncForm.categoryGroup,
      keyword: syncForm.keyword,
      sources: syncForm.sources,
      limitPerSource: 4
    })
    ElMessage.success(res.message || '全行业联网同步完成')
    await Promise.all([loadAnalytics(), loadTabData('sync', true)])
  } finally {
    syncing.value = false
  }
}

async function triggerReclean() {
  recleaning.value = true
  try {
    const res = await http.post('/sync/reclean')
    ElMessage.success(`已重新清洗 ${res.cleanedCount ?? 0} 个存量联网岗位并刷新向量与缓存`)
    await loadAnalytics()
  } finally {
    recleaning.value = false
  }
}

function debouncedLoadSkills() {
  if (skillSearchTimer) clearTimeout(skillSearchTimer)
  skillSearchTimer = setTimeout(() => {
    loadSkills()
  }, 300)
}

async function loadSkills() {
  tabLoading.skills = true
  try {
    skills.value = (await http.get('/skills', { params: { keyword: skillKw.value } })) || []
  } finally {
    tabLoading.skills = false
  }
}

async function reviewJob(id, approved, reason = '') {
  await http.post(`/admin/jobs/${id}/review`, { approved, reason })
  ElMessage.success(approved ? '已审核通过并上架' : '已驳回该岗位')
  await Promise.all([loadAnalytics(), loadTabData('jobs', true)])
}

async function promptRejectJob(row) {
  try {
    const { value } = await ElMessageBox.prompt(
      `请输入驳回岗位「${row.title}」的修改意见，将反馈给发布 HR：`,
      '驳回岗位确认',
      {
        type: 'warning',
        confirmButtonText: '确认驳回',
        cancelButtonText: '取消',
        inputPlaceholder: '例如：请补充具体岗位职责、任职年限与核心技能要求'
      }
    )
    await reviewJob(row.id, false, (value || '').trim() || '岗位描述需补充完善')
  } catch {
    // Cancelled
  }
}

async function confirmToggleUser(u) {
  const nextStatus = u.status === 1 ? 0 : 1
  try {
    await ElMessageBox.confirm(
      nextStatus === 0
        ? `确认禁用用户「${u.username}（${u.realName}）」吗？禁用后该账号当前登录令牌将立即失效。`
        : `确认重新启用用户「${u.username}（${u.realName}）」吗？`,
      '账号状态变更确认',
      { type: nextStatus === 0 ? 'warning' : 'info' }
    )
  } catch {
    return
  }
  await http.patch(`/admin/users/${u.id}/status`, { status: nextStatus })
  ElMessage.success('用户状态已更新并实时生效')
  await loadTabData('users', true)
}

function openSkillDialog(row) {
  if (!row) {
    Object.assign(skillForm, { id: null, canonicalName: '', category: 'BACKEND', aliasesText: '' })
  } else {
    Object.assign(skillForm, {
      id: row.id,
      canonicalName: row.canonicalName,
      category: row.category,
      aliasesText: (row.aliases || []).join(', ')
    })
  }
  skillDialog.value = true
}

async function submitSkill() {
  if (!skillForm.canonicalName.trim()) {
    return ElMessage.warning('请填写标准技能名')
  }
  const payload = {
    canonicalName: skillForm.canonicalName.trim(),
    category: skillForm.category,
    aliases: skillForm.aliasesText.split(/[,，]/).map((x) => x.trim()).filter(Boolean)
  }
  if (skillForm.id) {
    await http.put(`/skills/${skillForm.id}`, payload)
  } else {
    await http.post('/skills', payload)
  }
  ElMessage.success('技能词典已更新并原子刷新缓存')
  skillDialog.value = false
  await loadSkills()
}

async function confirmDeleteSkill(row) {
  try {
    await ElMessageBox.confirm(`确认删除标准技能「${row.canonicalName}」及其全部同义词别名吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  await http.delete(`/skills/${row.id}`)
  ElMessage.success('技能已删除')
  await loadSkills()
}

async function saveConfig(key, value) {
  configMap[key] = value
  await http.put('/admin/configs', { [key]: value })
  ElMessage.success('配置已实时生效')
}

async function saveWeights() {
  const payload = {}
  weightKeys.forEach((w) => {
    const val = Number(weightNumbers[w.key])
    payload[w.key] = String(Number.isFinite(val) ? val : DEFAULT_WEIGHTS[w.key])
  })
  await http.put('/admin/configs', payload)
  Object.assign(configMap, payload)
  ElMessage.success('六维匹配权重已保存并已失效旧推荐缓存')
}

async function resetDefaultWeights() {
  Object.assign(weightNumbers, DEFAULT_WEIGHTS)
  await saveWeights()
}

onMounted(loadAnalytics)
</script>

<style scoped>
.stats-grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 14px;
  margin-bottom: 18px;
}
.stat-card {
  padding: 16px;
  text-align: center;
}
.sc-val {
  font-size: 24px;
  font-weight: 700;
  color: var(--brand-primary-dark);
}
.sc-lbl {
  font-size: 12.5px;
  color: var(--text-main);
  margin-top: 4px;
  font-weight: 500;
}
.sc-sub {
  font-size: 11px;
  color: var(--text-muted);
  margin-top: 3px;
}
.dash-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 18px;
}
.dash-panel {
  border: 1px solid var(--border-light);
  border-radius: 10px;
  padding: 16px;
  background: #fcfefe;
  min-width: 0;
}
.chart-box {
  height: 310px;
  width: 100%;
}
.chart-box.sm {
  height: 260px;
}
.parse-kpi-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  padding: 8px 12px;
  border-radius: 8px;
  background: #f0fbfa;
  font-size: 12.5px;
  color: var(--text-secondary);
  margin-bottom: 8px;
}
.parse-kpi-strip b {
  color: var(--brand-primary-dark);
}
.eval-chart-wrap {
  border: 1px solid var(--border-light);
  border-radius: 10px;
  padding: 16px;
  background: #fcfefe;
  margin-bottom: 16px;
}
.case-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}
.case-col {
  border: 1px solid var(--border-light);
  border-radius: 8px;
  padding: 10px 12px;
  background: #fff;
}
.cc-head {
  font-size: 13px;
  font-weight: 600;
  color: var(--brand-primary-dark);
  margin-bottom: 8px;
}
.cc-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  padding: 4px 0;
  border-bottom: 1px dashed #eef2f6;
}
.cc-row:last-child {
  border-bottom: none;
}
.cc-tags {
  display: flex;
  gap: 4px;
  flex-shrink: 0;
}
.config-box {
  padding: 16px;
  background: #f6fbfb;
  border: 1px solid #d5efef;
  border-radius: 10px;
}
.weight-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  align-items: center;
}
.w-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.sync-stats-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
@media (max-width: 1080px) {
  .stats-grid {
    grid-template-columns: repeat(3, 1fr);
  }
  .dash-grid,
  .case-grid {
    grid-template-columns: 1fr;
  }
}
@media (max-width: 600px) {
  .stats-grid {
    grid-template-columns: repeat(2, 1fr);
    gap: 10px;
  }
  .sc-val {
    font-size: 20px;
  }
}
</style>
