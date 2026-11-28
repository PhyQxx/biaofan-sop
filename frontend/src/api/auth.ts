import request from './index'
import type { ApiResponse } from '@/types'

/**
 * 账号相关接口
 * 注意：这些接口业务失败时 HTTP 状态仍为 200，需要按返回的 code 判断
 */

/** 发送短信验证码（同一手机号 60 秒内只能发送一次） */
export const sendSmsCode = (phone: string) =>
  request.post<unknown, ApiResponse<void>>('/auth/send-code', { phone })

/** 修改用户名 */
export const updateProfile = (username: string) =>
  request.put<unknown, ApiResponse<void>>('/user/profile', { username })

/** 修改密码 */
export const updatePassword = (oldPassword: string, newPassword: string) =>
  request.put<unknown, ApiResponse<void>>('/user/password', { oldPassword, newPassword })

/** 修改手机号（需要新手机号的短信验证码） */
export const updatePhone = (phone: string, code: string) =>
  request.put<unknown, ApiResponse<void>>('/user/phone', { phone, code })

/** 忘记密码：短信验证码校验通过后重置密码 */
export const resetPassword = (phone: string, code: string, newPassword: string) =>
  request.post<unknown, ApiResponse<void>>('/auth/reset-password', { phone, code, newPassword })
