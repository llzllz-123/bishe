export const JOB_TYPE_MAP = {
  CAMPUS: '校园招聘',
  INTERN: '实习岗位',
  FULLTIME: '社会招聘'
}

export const APP_STATUS_MAP = {
  PENDING: { label: '待筛选', type: 'info' },
  SCREENED: { label: '初筛通过', type: 'primary' },
  INTERVIEW: { label: '面试邀请', type: 'warning' },
  OFFER: { label: '已发 Offer', type: 'success' },
  REJECTED: { label: '暂不匹配', type: 'danger' }
}

export const JOB_STATUS_MAP = {
  PUBLISHED: { label: '已上架', type: 'success' },
  PENDING_REVIEW: { label: '待审核', type: 'warning' },
  REJECTED: { label: '已驳回', type: 'danger' },
  OFFLINE: { label: '已下架', type: 'info' }
}

export const TASK_STATUS_MAP = {
  UPLOADED: { label: '排队中', type: 'info' },
  EXTRACTING: { label: '文本提取中', type: 'warning' },
  OCR_RUNNING: { label: 'OCR 识别中', type: 'warning' },
  AI_PARSING: { label: 'AI 抽取中', type: 'primary' },
  WAITING_CONFIRM: { label: '待核对确认', type: 'warning' },
  COMPLETED: { label: '已完成', type: 'success' },
  FAILED: { label: '解析失败', type: 'danger' }
}

export const ROLE_MAP = {
  STUDENT: { label: '求职学生', type: 'success' },
  HR: { label: '企业 HR', type: 'warning' },
  ADMIN: { label: '平台管理员', type: 'danger' }
}

export const HOT_CITIES = ['全部', '广州', '深圳', '杭州', '上海', '北京', '成都', '武汉', '远程']

export function formatJobType(v) {
  return JOB_TYPE_MAP[v] || v || '不限'
}

export function formatAppStatus(v) {
  return APP_STATUS_MAP[v]?.label || v || '未知'
}

export function appStatusTagType(v) {
  return APP_STATUS_MAP[v]?.type || 'info'
}

export function formatJobStatus(v) {
  return JOB_STATUS_MAP[v]?.label || v || '未知'
}

export function jobStatusTagType(v) {
  return JOB_STATUS_MAP[v]?.type || 'info'
}

export function formatTaskStatus(v) {
  return TASK_STATUS_MAP[v]?.label || v || '未知'
}

export function taskStatusTagType(v) {
  return TASK_STATUS_MAP[v]?.type || 'info'
}

export function formatRole(v) {
  return ROLE_MAP[v]?.label || v || '未知'
}

export function roleTagType(v) {
  return ROLE_MAP[v]?.type || 'info'
}
