/**
 * API 统一配置
 * 所有接口请求都通过这个模块
 *
 * 约定：
 * - 后端分页接口返回 { records, total, ... }，普通列表接口直接返回数组
 * - 业务失败时 HTTP 状态仍可能是 200，需要看返回体的 code，request 中已统一处理
 * - 每个接口都对应后端真实存在的路由
 */

const BASE_URL = (() => {
  const env = import.meta.env.VITE_API_BASE
  return env && env.trim() !== '' ? env.trim() : 'http://localhost:8013'
})()

// Token 存储键（与 PC 端一致）
const TOKEN_KEY = 'bf_token'
const USER_ID_KEY = 'bf_userId'
const USER_INFO_KEY = 'bf_userInfo'

export { BASE_URL, TOKEN_KEY, USER_ID_KEY, USER_INFO_KEY }

/**
 * 取出分页接口中的记录数组（兼容直接返回数组的接口）
 */
export function recordsOf(res) {
  const data = res && res.data
  if (Array.isArray(data)) return data
  if (data && Array.isArray(data.records)) return data.records
  return []
}

/**
 * 把后端返回的相对地址（/uploads/...）补全为可访问的完整地址
 */
export function resolveFileUrl(url) {
  if (!url) return ''
  if (/^(https?:)?\/\//i.test(url) || url.startsWith('data:')) return url
  return BASE_URL + url
}

// 401 跳转锁，防止多个 401 响应重复跳转登录页
let isRedirecting = false

// ---------- token 续期（4.6） ----------
// 多个请求同时 401 时只发一次刷新，其余等待结果后重试
let refreshingPromise = null

function refreshAccessToken() {
  if (refreshingPromise) return refreshingPromise
  refreshingPromise = new Promise((resolve) => {
    const refreshToken = uni.getStorageSync('bf_refresh_token')
    if (!refreshToken) return resolve(null)
    uni.request({
      url: BASE_URL + '/api/auth/refresh',
      method: 'POST',
      data: { refreshToken },
      timeout: 10000,
      success: (res) => {
        if (res.statusCode === 200 && res.data.code === 200 && res.data.data && res.data.data.token) {
          uni.setStorageSync(TOKEN_KEY, res.data.data.token)
          uni.setStorageSync('bf_refresh_token', res.data.data.refreshToken)
          resolve(res.data.data.token)
        } else {
          resolve(null)
        }
      },
      fail: () => resolve(null)
    })
  }).then((result) => {
    refreshingPromise = null
    return result
  })
  return refreshingPromise
}

/**
 * 通用请求封装
 * options.silent 为 true 时不弹出错误提示（用于后台静默请求）
 */
function request(options) {
  // 先写 resolve/reject 占位，便于 401 重试路径复用
  let doRequest
  const promise = new Promise((resolve, reject) => { doRequest = { resolve, reject } })
  // 实际发起（允许 401 刷新后重试一次）
  function send(retryAfterRefresh) {
    const token = uni.getStorageSync(TOKEN_KEY)
    const toast = (title) => {
      if (!options.silent) uni.showToast({ title, icon: 'none' })
    }
    uni.request({
      url: BASE_URL + options.url,
      method: options.method || 'GET',
      data: options.data || {},
      header: {
        'Content-Type': 'application/json',
        'Authorization': token ? `Bearer ${token}` : '',
        ...options.header
      },
      timeout: options.timeout || 30000,
      success: async (res) => {
        if (res.statusCode === 200 || res.statusCode === 201) {
          if (res.data.code === 200 || res.data.code === 0) {
            doRequest.resolve(res.data)
          } else if (res.data.code === 401) {
            await handle401(res, retryAfterRefresh)
          } else {
            toast(res.data.message || '请求失败')
            doRequest.reject(res.data)
          }
        } else if (res.statusCode === 401) {
          await handle401(res, retryAfterRefresh)
        } else {
          // 无权限等情况后端返回 Result JSON，优先展示其中的提示
          const message = res.data && res.data.message
          toast(message || `网络错误（${res.statusCode}）`)
          doRequest.reject(res)
        }
      },
      fail: (err) => {
        toast('网络请求失败')
        doRequest.reject(err)
      }
    })
  }

  /**
   * 401 处理：先尝试用 refresh token 续期并重试一次；失败才跳登录
   */
  async function handle401(res, retryAfterRefresh) {
    if (!retryAfterRefresh) {
      const newToken = await refreshAccessToken()
      if (newToken) {
        send(true)
        return
      }
    }
    if (isRedirecting) {
      doRequest.reject(new Error('登录已过期'))
      return
    }
    isRedirecting = true
    uni.removeStorageSync(TOKEN_KEY)
    uni.removeStorageSync('bf_refresh_token')
    uni.reLaunch({
      url: '/pages/login/login',
      complete: () => {
        // 延迟解锁，确保跳转完成
        setTimeout(() => { isRedirecting = false }, 1500)
      }
    })
    doRequest.reject(new Error('登录已过期'))
  }

  send(false)
  return promise
}

/**
 * 统一处理 401，加锁防止重复跳转
 */
function handle401() {
  if (isRedirecting) return
  isRedirecting = true
  uni.removeStorageSync(TOKEN_KEY)
  uni.reLaunch({
    url: '/pages/login/login',
    complete: () => {
      // 延迟解锁，确保跳转完成
      setTimeout(() => { isRedirecting = false }, 1500)
    }
  })
}

export default {
  ecosystem: {
    organizations: () => request({ url: '/api/organizations/my' }),
    growth: (section, data = {}) => request({ url: '/api/gamification/' + section, data }),
    redeem: (productId, orgId) => request({
      url: '/api/gamification/score/redeem' + (orgId ? '?orgId=' + orgId : ''),
      method: 'POST', data: { productId }
    }),
    market: (favorites, data) => request({
      url: '/api/marketplace/templates' + (favorites ? '/favorites' : ''), data
    }),
    template: (id, action = '', method = 'GET', data = {}) => request({
      url: '/api/marketplace/templates/' + encodeURIComponent(id) + action, method, data
    }),
    rename: username => request({ url: '/api/user/profile', method: 'PUT', data: { username } })
  },
  baseUrl: BASE_URL,

  // ========== 认证相关 ==========
  auth: {
    // 带 refresh token 的登录（4.6 token 续期）
    login(data) {
      return request({ url: '/api/auth/login-with-refresh', method: 'POST', data })
    },
    // 同一手机号 60 秒内只能发送一次
    sendCode(phone) {
      return request({ url: '/api/auth/send-code', method: 'POST', data: { phone } })
    },
    // data: { phone, code, password, username }，昵称为后端必填
    register(data) {
      return request({ url: '/api/auth/register', method: 'POST', data })
    },
    me() {
      return request({ url: '/api/auth/me' })
    }
  },

  // ========== 执行单（派发的任务、自己发起的单次执行） ==========
  execution: {
    // 我的执行单，status 为空查全部
    my(page = 1, limit = 20, status) {
      const data = { page, pageSize: limit }
      if (status) data.status = status
      return request({ url: '/api/sop/executions/my', data })
    },
    // 执行单详情：{ execution, sop, records }
    detail(id) {
      return request({ url: `/api/sop/executions/${id}` })
    },
    // 开始执行某个 SOP，返回执行单（已有未完成的会直接返回）
    start(sopId) {
      return request({ url: `/api/sop/executions/${sopId}/start`, method: 'POST' })
    },
    // 激活待执行的执行单
    activate(id) {
      return request({ url: `/api/sop/executions/${id}/activate`, method: 'POST' })
    },
    // 步骤打卡，data: { notes, imageUrl, checkData }
    completeStep(executionId, stepIndex, data) {
      return request({
        url: `/api/sop/executions/${executionId}/steps/${stepIndex}/complete`,
        method: 'POST',
        data
      })
    },
    // 结束执行：步骤已全部完成才算完成，否则记为已终止
    finish(id) {
      return request({ url: `/api/sop/executions/${id}/finish`, method: 'POST' })
    },
    // 异常上报，data: { type, description }
    reportException(executionId, data) {
      return request({ url: `/api/sop/exceptions/${executionId}/report`, method: 'POST', data })
    }
  },

  // ========== 周期实例 ==========
  instance: {
    // 我的周期实例，status 为空查全部
    myInstances(status, page = 1, limit = 20) {
      const data = { page, pageSize: limit }
      if (status) data.status = status
      return request({ url: '/api/instance/my', data })
    },
    // 实例详情：{ instance, sop, executionId, records }
    detail(id) {
      return request({ url: `/api/instance/${id}` })
    },
    activate(id) {
      return request({ url: `/api/instance/${id}/activate`, method: 'POST' })
    },
    // 步骤打卡，data: { notes, imageUrl }
    completeStep(id, stepIndex, data) {
      return request({ url: `/api/instance/${id}/steps/${stepIndex}/complete`, method: 'POST', data })
    },
    finish(id) {
      return request({ url: `/api/instance/${id}/finish`, method: 'POST' })
    },
    // 逾期后补做：恢复为可执行状态，并顺延补做期限
    resume(id) {
      return request({ url: `/api/instance/${id}/resume`, method: 'POST' })
    }
  },

  // ========== 派发 ==========
  dispatch: {
    // 派发给我的任务（含执行单状态）
    received() {
      return request({ url: '/api/sop/dispatches/received' })
    }
  },

  // ========== 异常记录 ==========
  exception: {
    // 我上报的异常记录，status 可选
    my(status) {
      return request({ url: '/api/sop/exceptions', data: status ? { status } : {} })
    }
  },

  // ========== SOP 相关 ==========
  sop: {
    detail(id) {
      return request({ url: `/api/sop/${id}` })
    },
    // 对当前用户可见的已发布 SOP（个人 + 组织）
    listTemplates(params) {
      return request({ url: '/api/sop/templates', data: params })
    }
  },

  // ========== 通知相关 ==========
  notification: {
    list(page = 1, limit = 20) {
      return request({ url: '/api/notifications', data: { page, pageSize: limit } })
    },
    unreadCount() {
      return request({ url: '/api/notifications/unread-count', silent: true })
    },
    markRead(id) {
      return request({ url: `/api/notifications/${id}/read`, method: 'PUT' })
    },
    markAllRead() {
      return request({ url: '/api/notifications/read-all', method: 'PUT' })
    }
  },

  // ========== 文件上传 ==========
  upload: {
    /**
     * 拍照并返回本地临时路径数组；用户取消时返回空数组
     * sizeType 指定 compressed，直接取压缩图，避免原图过大上传缓慢
     */
    chooseImages(count = 1) {
      return new Promise((resolve, reject) => {
        uni.chooseImage({
          count,
          sizeType: ['compressed'],
          sourceType: ['camera'],
          success: (res) => resolve(res.tempFilePaths || []),
          fail: (err) => {
            if (err && /cancel/i.test(err.errMsg || '')) {
              resolve([])
            } else {
              reject(err)
            }
          }
        })
      })
    },
    // 上传图片，成功返回 { code, data: { url } }
    image(filePath) {
      return new Promise((resolve, reject) => {
        const token = uni.getStorageSync(TOKEN_KEY)
        uni.uploadFile({
          url: BASE_URL + '/api/upload/image',
          filePath,
          name: 'file',
          header: { Authorization: token ? `Bearer ${token}` : '' },
          success: (res) => {
            try {
              const data = JSON.parse(res.data)
              if (data.code === 200) {
                resolve(data)
              } else {
                uni.showToast({ title: data.message || '上传失败', icon: 'none' })
                reject(new Error(data.message || '上传失败'))
              }
            } catch (e) {
              reject(new Error('上传响应解析失败'))
            }
          },
          fail: reject
        })
      })
    }
  },

  // ========== 推送相关 ==========
  push: {
    // 注册客户端 CID
    registerCid(clientId) {
      return request({ url: '/api/push/register', method: 'POST', data: { clientId }, silent: true })
    }
  }
}
