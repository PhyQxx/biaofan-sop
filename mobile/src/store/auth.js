/**
 * 认证状态管理
 */
import { defineStore } from 'pinia'
import api from '../api'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: uni.getStorageSync('bf_token') || '',
    userId: uni.getStorageSync('bf_userId') || '',
    userInfo: (() => {
      try {
        // Load safe minimal user info only — never expose sensitive fields
        const raw = uni.getStorageSync('bf_safeUserInfo')
        return raw ? (typeof raw === 'string' ? JSON.parse(raw) : raw) : null
      } catch { return null }
    })()
  }),

  getters: {
    isLoggedIn: (state) => !!state.token
  },

  actions: {
    async login(phone, password) {
      try {
        const res = await api.auth.login({ phone, password })
        if (res.data && res.data.token) {
          this.token = res.data.token
          // 存 refresh token（4.6 token 续期）
          if (res.data.refreshToken) {
            uni.setStorageSync('bf_refresh_token', res.data.refreshToken)
          }
          // 登录接口只返回 token，用户昵称等信息需要单独获取
          let profile = {}
          try {
            const me = await api.auth.me()
            if (me.code === 200 && me.data) profile = me.data
          } catch (e) {
            // 获取用户信息失败不影响登录
          }
          this.userId = profile.id || ''
          this.userInfo = { id: profile.id, nickname: profile.username, avatar: profile.avatar }

          uni.setStorageSync('bf_token', this.token)
          uni.setStorageSync('bf_userId', this.userId)
          // Store only minimal safe info (id, nickname, avatar) — NOT email/phone/sensitive fields
          const safeInfo = {
            id: this.userInfo?.id,
            nickname: this.userInfo?.nickname,
            avatar: this.userInfo?.avatar,
          }
          uni.setStorageSync('bf_safeUserInfo', JSON.stringify(safeInfo))

          return res
        }
        throw new Error('登录失败')
      } catch (e) {
        throw e
      }
    },

    async sendCode(phone) {
      return await api.auth.sendCode(phone)
    },

    logout() {
      this.token = ''
      this.userId = ''
      this.userInfo = null

      uni.removeStorageSync('bf_token')
      uni.removeStorageSync('bf_refresh_token')
      uni.removeStorageSync('bf_userId')
      uni.removeStorageSync('bf_safeUserInfo')
      uni.removeStorageSync('bf_userInfo')

      uni.reLaunch({ url: '/pages/login/login' })
    },

    checkLogin() {
      if (!this.token) {
        uni.reLaunch({ url: '/pages/login/login' })
        return false
      }
      return true
    }
  }
})
