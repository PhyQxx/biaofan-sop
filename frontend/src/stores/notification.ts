/**
 * 通知状态管理模块
 * 负责获取和管理用户的未读通知数量
 */
import { defineStore } from 'pinia'
import { ref } from 'vue'
import request from '@/api'
import type { ApiResponse } from '@/types'

export const useNotificationStore = defineStore('notification', () => {
  // unreadCount: 未读通知数量
  const unreadCount = ref(0)

  /**
   * 获取未读通知数量
   * 使用后端的统计接口，而不是拉列表后在前端计数
   */
  async function fetchUnreadCount() {
    try {
      const res = await request.get<unknown, ApiResponse<{ count: number }>>('/notifications/unread-count')
      if (res.code === 200) {
        unreadCount.value = Number(res.data?.count ?? 0)
      }
    } catch (e) {
      console.error('[notification] fetchUnreadCount failed:', e)
    }
  }

  return { unreadCount, fetchUnreadCount }
})
