
/**
 * Axios 实例封装
 * - baseURL: /api
 * - 请求拦截器：自动附加 Authorization: Bearer ***
 * - 响应拦截器：
 *   - 2xx: 解包 data，直接返回
 *   - 401: 清除 bf_token，跳转 /login
 *   - 其他: 弹出错误提示
 * - 各模块 API 函数：auth / sop / execution / gamification / admin / stats / marketplace
 *
 * [安全说明 - CSRF 防护]
 * 本系统使用 JWT 存储在 localStorage，通过 Authorization: Bearer {token} 头部发送。
 * 由于 JWT 不在 Cookie 中，浏览器会自动阻止跨域请求携带该令牌（Cookie 才会自动携带）。
 * 因此传统 CSRF 攻击（利用 Cookie 自动发送特性）不适用于本系统。
 * CSRF token 在此架构下非必需，但如果未来改用 httpOnly Cookie 存储 JWT，
 * 则必须重新启用 CSRF 防护。
 */

// 引入 axios HTTP 请求库
import axios from 'axios'
// 引入 Element Plus 的 Message 组件，用于显示提示信息
import { ElMessage } from 'element-plus'
// 引入路由实例，用于处理 401 未授权时跳转到登录页
import router from '@/router'

// ---------- token 续期（4.6） ----------
// 多个请求同时 401 时只发一次刷新，其余等待结果后重试
let refreshingPromise: Promise<string | null> | null = null

async function refreshAccessToken(): Promise<string | null> {
  if (refreshingPromise) return refreshingPromise
  refreshingPromise = (async () => {
    try {
      const refreshToken = localStorage.getItem('bf_refresh_token')
      if (!refreshToken) return null
      const res = await axios.post('/api/auth/refresh', { refreshToken }, { timeout: 10000 })
      if (res.data?.code === 200 && res.data.data?.token) {
        localStorage.setItem('bf_token', res.data.data.token)
        localStorage.setItem('bf_refresh_token', res.data.data.refreshToken)
        return res.data.data.token as string
      }
      return null
    } catch {
      return null
    } finally {
      refreshingPromise = null
    }
  })()
  return refreshingPromise
}

// 创建 axios 请求实例，配置基础路径和超时时间
const request = axios.create({
  baseURL: '/api',  // API 请求的基础 URL
  timeout: 10000,  // 请求超时时间：10秒
})

// 请求拦截器：在每个请求发送前执行
request.interceptors.request.use((config) => {
  // 从 localStorage 中获取 token
  const token = localStorage.getItem('bf_token')
  if (token) {
    // 如果存在 token，将其添加到请求头的 Authorization 字段
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

// 响应拦截器：在收到响应后执行
request.interceptors.response.use(
  // 成功响应：直接返回 response.data
  (response) => response.data,
  // 错误响应：统一处理错误逻辑
  async (error) => {
    const original = error.config
    // 如果是 401 未授权错误（token 过期或无效）
    if (error.response?.status === 401 && original && !original._retried) {
      // 尝试用 refresh token 续期后重试一次（4.6）
      original._retried = true
      const newToken = await refreshAccessToken()
      if (newToken) {
        original.headers.Authorization = `Bearer ${newToken}`
        return request(original)
      }
      // 续期失败：清除本地存储的 token 和 user_id，跳转登录
      localStorage.removeItem('bf_token')
      localStorage.removeItem('bf_refresh_token')
      localStorage.removeItem('bf_user_id')
      router.push('/login')
    } else if (error.response?.status === 401) {
      localStorage.removeItem('bf_token')
      localStorage.removeItem('bf_refresh_token')
      localStorage.removeItem('bf_user_id')
      router.push('/login')
    } else {
      // 其他错误：显示错误提示信息
      ElMessage.error(error.response?.data?.message || '请求失败')
    }
    // 返回被拒绝的 Promise，便于调用方捕获错误
    return Promise.reject(error)
  }
)

// 导出配置好的 axios 实例，供项目中发起 API 请求使用
export default request
