import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '../router'

// 为什么 baseURL 用相对路径 /api：
// 本地开发走 Vite proxy，生产走 Nginx 同源反代，全程同源；
// CORS 白名单是给"直连后端域名"的备用场景准备的，正常部署用不到。
const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 10000
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('demo_token')
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

http.interceptors.response.use(
  (res) => res.data,
  (error) => {
    const status = error.response?.status
    const data = error.response?.data || {}
    const url = error.config?.url || ''

    if (status === 401 && !url.includes('/auth/login')) {
      // token 过期/无效：清掉本地会话并回到登录页
      localStorage.removeItem('demo_token')
      localStorage.removeItem('demo_user')
      if (router.currentRoute.value.name !== 'login') {
        ElMessage.warning('登录已失效，请重新登录')
        router.push({ name: 'login' })
      }
    } else if (status === 429) {
      // 限流属于全局性提示，页面无需再重复展示
      ElMessage.error(data.message || '操作过于频繁，请稍后再试')
    }
    // 其余业务错误（400/403/409 等）由各页面自行展示，避免双份提示
    return Promise.reject(error)
  }
)

export default http
