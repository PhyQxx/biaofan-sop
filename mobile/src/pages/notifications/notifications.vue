<template>
  <view class="container marine notifications-page">
    <!-- 全部已读按钮 -->
    <view class="header-actions" v-if="notifications.length > 0">
      <text class="mark-all" @click="onlyUnread = !onlyUnread">{{ onlyUnread ? '显示全部' : '只看未读' }}</text>
      <text class="mark-all" @click="markAllRead">全部标为已读</text>
    </view>

    <!-- 通知列表 -->
    <scroll-view
      scroll-y
      class="list-container"
      @refresherrefresh="onRefresh"
      :refresher-enabled="true"
      :refresher-triggered="refreshing"
    >
      <view v-if="visibleNotifications.length === 0" class="empty-state">
        <text class="icon">🔔</text>
        <text>{{ onlyUnread ? '当前列表没有未读通知' : '暂无通知' }}</text>
      </view>

      <view
        v-for="item in visibleNotifications"
        :key="item.id"
        class="notification-card"
        :class="{ unread: !item.isRead }"
        @click="handleNotification(item)"
      >
        <view class="notif-icon">
          <text class="icon-text">{{ metaOf(item.type).icon }}</text>
        </view>

        <view class="notif-content">
          <view class="notif-header">
            <text class="notif-title">{{ item.title }}</text>
            <text class="notif-time">{{ relativeTime(item.createdAt) }}</text>
          </view>
          <!--
            XSS 安全说明：
            Vue 的 {{ }} 插值默认会对内容进行 HTML 转义，防止 XSS 攻击。
            此处使用 {{ item.content }} 而非 v-html="item.content" 是正确的做法。
            如果未来需要支持富文本显示，请确保后端返回的内容已经过严格过滤。
          -->
          <view class="notif-body">{{ item.content }}</view>
          <view class="notif-type">{{ metaOf(item.type).label }}</view>
        </view>

        <view class="unread-dot" v-if="!item.isRead"></view>
      </view>

      <view class="load-more" v-if="hasMore" @click="loadMore">
        <text>{{ loading ? '加载中...' : '加载更多' }}</text>
      </view>
    </scroll-view>
  </view>
</template>

<script>


/**
 * 移动端通知列表页
 * - 分页加载（后端返回 { records, total }）
 * - 通知类型与后端各处发送时使用的 type 保持一致
 * - 点击标记已读，并跳转到对应的执行任务
 */
import api, { recordsOf } from '../../api'
import { relativeTime } from '../../common/utils'

const PAGE_SIZE = 20

/** 通知类型：图标与文案 */
const TYPE_META = {
  execution_assigned: { icon: '📥', label: '任务派发' },
  execution_started: { icon: '▶️', label: '开始执行' },
  execution_completed: { icon: '✅', label: '执行完成' },
  execution_cancelled: { icon: '⏹️', label: '执行终止' },
  execution_overdue: { icon: '🔴', label: '执行逾期' },
  execution_resumed: { icon: '▶️', label: '恢复执行' },
  schedule_triggered: { icon: '⏰', label: '定时提醒' },
  step_completed: { icon: '✔️', label: '步骤完成' },
  exception_reported: { icon: '⚠️', label: '异常上报' },
  exception_resolved: { icon: '🔧', label: '异常处理' },
  sop_review_requested: { icon: '📝', label: '审核申请' },
  badge_unlocked: { icon: '🏅', label: '获得勋章' },
  image_verification_failed: { icon: '📷', label: '照片验证' },
  sop_approved: { icon: '👍', label: '审核通过' },
  sop_rejected: { icon: '✋', label: '审核驳回' },
  org_member_role_changed: { icon: '🎖️', label: '角色变更' },
  org_member_removed: { icon: '🚪', label: '移出组织' },
  org_ownership_transferred: { icon: '👑', label: '所有权转让' },
  org_join_requested: { icon: '🔑', label: '加入申请' },
  org_join_approved: { icon: '✅', label: '申请通过' },
  org_join_rejected: { icon: '❌', label: '申请驳回' }
}
const DEFAULT_META = { icon: '🔔', label: '通知' }

/** 与执行相关、但来源只记录了 SOP 的通知：点击后尝试打开对应的未完成任务 */
const TASK_RELATED_TYPES = [
  'execution_started', 'execution_completed', 'execution_cancelled', 'execution_overdue',
  'execution_resumed', 'schedule_triggered', 'step_completed', 'exception_reported', 'exception_resolved'
]

export default {
  data() {
    return {
      onlyUnread: false,
      notifications: [],
      page: 1,
      hasMore: false,
      loading: false,
      refreshing: false
    }
  },

  computed: {
    visibleNotifications() {
      return this.onlyUnread ? this.notifications.filter(item => !item.isRead) : this.notifications
    }
  },
  onShow() {
    this.page = 1
    this.loadNotifications()
  },

  onPullDownRefresh() {
    this.page = 1
    this.loadNotifications()
  },

  methods: {
    async loadNotifications() {
      this.loading = true
      try {
        const res = await api.notification.list(this.page, PAGE_SIZE)
        const list = recordsOf(res)
        this.notifications = this.page === 1 ? list : this.notifications.concat(list)
        const total = res.data && typeof res.data.total === 'number' ? res.data.total : this.notifications.length
        this.hasMore = this.notifications.length < total
      } catch (e) {
        console.error('加载通知失败:', e)
      } finally {
        uni.stopPullDownRefresh()
        this.refreshing = false
        this.loading = false
      }
    },

    loadMore() {
      if (this.hasMore && !this.loading) {
        this.page += 1
        this.loadNotifications()
      }
    },

    metaOf(type) {
      return TYPE_META[type] || DEFAULT_META
    },

    async handleNotification(item) {
      if (!item.isRead) {
        try {
          await api.notification.markRead(item.id)
          item.isRead = 1
        } catch (e) {
          // 标记失败不阻断跳转
        }
      }
      const sourceId = item.sourceId
      if (!sourceId) return

      // 来源直接是执行单
      if (item.sourceType === 'execution') {
        uni.navigateTo({ url: `/pages/execute/execute?executionId=${sourceId}` })
        return
      }

      // 来源是周期实例
      if (item.sourceType === 'instance') {
        uni.navigateTo({ url: `/pages/execute/execute?instanceId=${sourceId}` })
        return
      }

      // 来源是 SOP：找到我对该 SOP 的未完成任务
      if (TASK_RELATED_TYPES.includes(item.type)) {
        uni.showLoading({ title: '查找任务...' })
        try {
          const [instRes, execRes] = await Promise.all([
            api.instance.myInstances('', 1, 50),
            api.execution.my(1, 50).catch(() => null)
          ])
          const candidates = [
            ...recordsOf(instRes).map(t => ({ ...t, kind: 'instance' })),
            ...(execRes ? recordsOf(execRes).map(t => ({ ...t, kind: 'execution' })) : [])
          ]
          const task = candidates.find(t =>
            t.sopId === sourceId &&
            (t.status === 'pending' || t.status === 'in_progress' || t.status === 'abnormal')
          )
          if (task) {
            const query = task.kind === 'instance'
              ? `instanceId=${task.id}&sopId=${sourceId}`
              : `executionId=${task.id}`
            uni.navigateTo({ url: `/pages/execute/execute?${query}` })
          } else {
            uni.switchTab({ url: '/pages/index/index' })
          }
        } catch (e) {
          uni.switchTab({ url: '/pages/index/index' })
        } finally {
          uni.hideLoading()
        }
      }
      // 审核类等通知：移动端暂无对应页面，不做跳转
    },

    async markAllRead() {
      try {
        await api.notification.markAllRead()
        this.notifications.forEach((n) => { n.isRead = 1 })
        uni.showToast({ title: '已全部标为已读', icon: 'success' })
      } catch (e) {
        uni.showToast({ title: '操作失败', icon: 'none' })
      }
    },

    onRefresh() {
      this.refreshing = true
      this.page = 1
      this.loadNotifications()
    },

    relativeTime
  }
}
</script>


<style scoped>
.container {
  min-height: 100vh;
  background: #F5F5F5;
}

.header-actions {
  display: flex;
  justify-content: flex-end;
  padding: 20rpx 30rpx;
  background: #FFFFFF;
  border-bottom: 1px solid #E5E5E5;
}

.mark-all {
  font-size: 26rpx;
  color: #0067DC;
}

.list-container {
  height: calc(100vh - 60rpx);
  padding: 20rpx 30rpx;
}

.notification-card {
  display: flex;
  background: #FFFFFF;
  border-radius: 16rpx;
  padding: 30rpx;
  margin-bottom: 16rpx;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.05);
  position: relative;
}

.notification-card.unread {
  background: #F0F7FF;
}

.notif-icon {
  width: 80rpx;
  height: 80rpx;
  background: #F5F5F5;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-right: 20rpx;
  flex-shrink: 0;
}

.icon-text {
  font-size: 36rpx;
}

.notif-content {
  flex: 1;
}

.notif-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 10rpx;
}

.notif-title {
  font-size: 30rpx;
  font-weight: bold;
  color: #333;
  flex: 1;
  margin-right: 20rpx;
}

.notif-time {
  font-size: 22rpx;
  color: #999;
  flex-shrink: 0;
}

.notif-body {
  font-size: 26rpx;
  color: #666;
  line-height: 1.5;
  margin-bottom: 10rpx;
}

.notif-action {
  font-size: 24rpx;
  color: #0067DC;
}

.unread-dot {
  position: absolute;
  top: 30rpx;
  right: 30rpx;
  width: 16rpx;
  height: 16rpx;
  background: #F5222D;
  border-radius: 50%;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 150rpx 0;
  color: #999;
}

.empty-state .icon {
  font-size: 120rpx;
  margin-bottom: 20rpx;
}

/* 通知类型标签与加载更多 */
.notif-type {
  display: inline-block;
  margin-top: 8rpx;
  padding: 2rpx 14rpx;
  background: #EDF4FF;
  color: #0067DC;
  border-radius: 16rpx;
  font-size: 22rpx;
}

.load-more {
  display: flex;
  justify-content: center;
  padding: 24rpx 0 40rpx;
  color: #0067DC;
  font-size: 26rpx;
}
</style>
