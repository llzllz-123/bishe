import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '../router'
import { useAuthStore } from '../stores/auth'

const http = axios.create({
  baseURL: '/api/v1',
  timeout: 60000
})

let handling401 = false

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('token')
  if (token && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
  (resp) => {
    const res = resp.data
    if (res && typeof res.code === 'number') {
      if (res.code === 200) {
        return res.data
      }
      if (!resp.config?.silentError) {
        ElMessage.error(res.message || '请求失败')
      }
      return Promise.reject(new Error(res.message || '请求失败'))
    }
    return res
  },
  (err) => {
    if (axios.isCancel(err) || err?.code === 'ERR_CANCELED') {
      return Promise.reject(err)
    }
    const status = err?.response?.status
    const msg = err?.response?.data?.message || err.message || '网络异常'
    const silent = !!err?.config?.silentError
    if (status === 401) {
      const auth = useAuthStore()
      auth.clearLocalSession()
      if (!handling401) {
        handling401 = true
        if (!silent) {
          ElMessage.warning('登录状态已失效，请重新登录')
        }
        const cur = router.currentRoute.value
        if (cur.path !== '/login') {
          router.push({ path: '/login', query: { redirect: cur.fullPath } })
        }
        setTimeout(() => {
          handling401 = false
        }, 1500)
      }
    } else if (!silent) {
      ElMessage.error(msg)
    }
    return Promise.reject(err)
  }
)

export default http
