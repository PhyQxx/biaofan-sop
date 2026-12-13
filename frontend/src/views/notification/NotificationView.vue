<template>
  <div class="page-header"><h1>通知中心</h1></div>
  <div class="notif-toolbar">
    <div class="filter-tabs">
      <button class="filter-tab" :class="{ active: filter === null }" @click="filter = null">全部</button>
      <button class="filter-tab" :class="{ active: filter === 0 }" @click="filter = 0">未读 ({{ unreadCount }})</button>
      <button class="filter-tab" :class="{ active: filter === 1 }" @click="filter = 1">已读</button>
    </div>
    <button v-if="unreadCount" class="btn-read-all" @click="markAllRead">全部已读</button>
  </div>

  <!-- Notification List -->
  <div class="notif-list" v-if="filteredNotifications.length">
    <div
      v-for="n in filteredNotifications"
      :key="n.id"
      class="notif-card"
      :class="{ unread: !n.isRead }"
      role="button" tabindex="0" @keydown.enter="handleClick(n)" @click="handleClick(n)"
    >
      <div class="notif-icon">{{ metaOf(n.type).icon }}</div>
      <div class="notif-body">
        <div class="notif-header">
          <div class="notif-title">{{ n.title }}</div>
          <div class="notif-time">{{ formatDate(n.createdAt) }}</div>
        </div>
        <div class="notif-content" v-if="n.content">{{ n.content }}</div>
        <div class="notif-tag" :class="metaOf(n.type).tag">{{ metaOf(n.type).label }}</div>
      </div>
      <div class="notif-unread-dot" v-if="!n.isRead"></div>
    </div>
    <button v-if="hasMore" class="btn-load-more" :disabled="loading" @click="loadMore">
      {{ loading ? '加载中...' : '加载更多' }}
    </button>
  </div>
  <div v-else class="empty-state">
    <div class="empty-icon">🔔</div>
    <p>{{ filter === 0 ? '没有未读通知' : '暂无通知' }}</p>
    <p class="empty-sub">执行 SOP 后会收到提醒</p>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端通知列表页
 * - 全部 / 未读 筛选
 * - 通知卡片（类型图标、标题、内容、时间）
 * - 标为已读 / 全部已读
 */
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useNotificationStore } from '@/stores/notification'
import request from '@/api'

interface NotificationItem {
  id: number
  type: string
  title: string
  content?: string
  sourceType?: string
  sourceId?: number | null
  isRead: number | boolean
  createdAt: string
}

/** 通知类型：图标 / 文案 / 标签样式，与后端各处 createAndDispatch 使用 type 保持一致 */
const TYPE_META: Record<string, { icon: string; label: string; tag: string }> = {
  execution_assigned: { icon: '📥', label: '任务派发', tag: 'tag-blue' },
  execution_started: { icon: '▶️', label: '开始执行', tag: 'tag-blue' },
  execution_completed: { icon: '✅', label: '执行完成', tag: 'tag-green' },
  execution_cancelled: { icon: '⏹️', label: '执行终止', tag: 'tag-gray' },
  execution_overdue: { icon: '🔴', label: '执行逾期', tag: 'tag-red' },
  execution_resumed: { icon: '▶️', label: '恢复执行', tag: 'tag-blue' },
  schedule_triggered: { icon: '⏰', label: '定时提醒', tag: 'tag-yellow' },
  step_completed: { icon: '✔️', label: '步骤完成', tag: 'tag-gray' },
  exception_reported: { icon: '⚠️', label: '异常上报', tag: 'tag-red' },
  exception_resolved: { icon: '🔧', label: '异常处理', tag: 'tag-green' },
  sop_review_requested: { icon: '📝', label: '审核申请', tag: 'tag-yellow' },
  badge_unlocked: { icon: '🏅', label: '获得勋章', tag: 'tag-yellow' },
  image_verification_failed: { icon: '📷', label: '照片验证', tag: 'tag-red' },
  sop_approved: { icon: '👍', label: '审核通过', tag: 'tag-green' },
  sop_rejected: { icon: '✋', label: '审核驳回', tag: 'tag-red' },
  org_member_role_changed: { icon: '🎖️', label: '角色变更', tag: 'tag-blue' },
  org_member_removed: { icon: '🚪', label: '移出组织', tag: 'tag-red' },
  org_ownership_transferred: { icon: '👑', label: '所有权转让', tag: 'tag-yellow' },
  org_join_requested: { icon: '🔑', label: '加入申请', tag: 'tag-yellow' },
  org_join_approved: { icon: '✅', label: '申请通过', tag: 'tag-green' },
  org_join_rejected: { icon: '❌', label: '申请驳回', tag: 'tag-red' },
}
const FALLBACK_META = { icon: '📋', label: '通知', tag: 'tag-gray' }
const metaOf = (type: string) => TYPE_META[type] ?? FALLBACK_META

/** 与执行相关、但来源只记录了 SOP 的通知：点击后进入执行台 */
const EXECUTION_RELATED_TYPES = [
  'execution_started', 'execution_completed', 'execution_cancelled', 'execution_overdue',
  'execution_resumed', 'schedule_triggered', 'step_completed', 'exception_reported', 'exception_resolved',
]

const PAGE_SIZE = 20

const router = useRouter()
const notifStore = useNotificationStore()
const notifications = ref<NotificationItem[]>([])
const filter = ref<number | null>(null)
const page = ref(1)
const hasMore = ref(false)
const loading = ref(false)
const unreadCount = computed(() => notifications.value.filter(n => !n.isRead).length)

const filteredNotifications = computed(() => {
  if (filter.value === null) return notifications.value
  return notifications.value.filter(n => Number(n.isRead) === filter.value)
})

const formatDate = (d: string) => {
  if (!d) return ''
  const date = new Date(d)
  const now = new Date()
  const diffMs = now.getTime() - date.getTime()
  const diffMin = Math.floor(diffMs / 60000)
  if (diffMin < 1) return '刚刚'
  if (diffMin < 60) return `${diffMin} 分钟前`
  if (diffMin < 1440) return `${Math.floor(diffMin / 60)} 小时前`
  return date.toLocaleDateString('zh-CN', { month: 'short', day: 'numeric' })
}

const loadNotifications = async () => {
  loading.value = true
  try {
    const res: any = await request.get('/notifications', { params: { page: page.value, pageSize: PAGE_SIZE } })
    if (res.code === 200) {
      // 后端返回分页对象 { records, total, ... }
      const data = res.data
      const list: NotificationItem[] = Array.isArray(data) ? data : (data?.records ?? [])
      notifications.value = page.value === 1 ? list : notifications.value.concat(list)
      const total = Array.isArray(data) ? list.length : Number(data?.total ?? 0)
      hasMore.value = notifications.value.length < total
    }
  } finally {
    loading.value = false
  }
}

const loadMore = () => {
  page.value += 1
  loadNotifications()
}

const handleClick = async (n: NotificationItem) => {
  if (!n.isRead) {
    try {
      await request.put(`/notifications/${n.id}/read`)
    } catch {
      // 标记已读失败不影响跳转
    }
    n.isRead = 1
    notifStore.fetchUnreadCount()
  }
  const sourceId = n.sourceId
  if (!sourceId) return
  if (n.sourceType === 'execution') {
    router.push(`/execution/${sourceId}`)
  } else if (n.sourceType === 'instance') {
    router.push(`/instance/${sourceId}`)
  } else if (EXECUTION_RELATED_TYPES.includes(n.type)) {
    router.push('/execution')
  } else if (n.type === 'sop_review_requested') {
    router.push('/org/approvals')
  } else {
    router.push(`/sop/${sourceId}/edit`)
  }
}

const markAllRead = async () => {
  await request.put('/notifications/read-all')
  for (const n of notifications.value) n.isRead = 1
  notifStore.fetchUnreadCount()
  ElMessage.success('已全部标记为已读')
}

onMounted(loadNotifications)
</script>

<style scoped>
.notif-toolbar {
  display: flex; align-items: center; justify-content: space-between;
  padding: 12px 0; margin-bottom: 4px;
}
.filter-tabs { display: flex; gap: 0; background: var(--color-bg-light-elevated); padding: 8px 12px; border-radius: var(--radius-xl); }
.filter-tab { padding: 6px 16px; border: none; background: transparent; border-radius: var(--radius-full); font-size: var(--font-size-sm); color: var(--color-text-light-secondary); cursor: pointer; transition: var(--transition-fast); }
.filter-tab.active { background: #E8ECFF; color: var(--color-primary); font-weight: 600; }
.btn-read-all { height: 30px; padding: 0 12px; background: var(--color-bg-light-elevated); color: var(--color-primary); border: 1px solid var(--color-primary); border-radius: var(--radius-sm); font-size: var(--font-size-xs); cursor: pointer; flex-shrink: 0; }

.notif-list { padding: 12px 0; display: flex; flex-direction: column; gap: 8px; }
.notif-card {
  background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 14px 16px;
  display: flex; align-items: flex-start; gap: 12px;
  cursor: pointer; transition: var(--transition-fast); position: relative;
  border: 1px solid transparent;
}
.notif-card:hover { background: #FAFBFF; border-color: #E8ECFF; }
.notif-card.unread { border-left: 3px solid var(--color-primary); }
.notif-icon { font-size: 22px; flex-shrink: 0; margin-top: 2px; }
.notif-body { flex: 1; }
.notif-header { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 4px; }
.notif-title { font-size: var(--font-size-base); font-weight: 600; color: var(--color-text-light-primary); flex: 1; }
.notif-time { font-size: var(--font-size-xs); color: var(--color-text-light-muted); flex-shrink: 0; margin-left: 8px; }
.notif-content { font-size: var(--font-size-sm); color: var(--color-text-light-secondary); line-height: 1.5; margin-bottom: 6px; }
.notif-tag { display: inline-block; font-size: var(--font-size-xs); padding: 1px 8px; border-radius: var(--radius-full); }
.btn-load-more { align-self: center; padding: 6px 20px; background: none; border: 1px solid var(--color-border-light); border-radius: var(--radius-md); font-size: var(--font-size-sm); color: var(--color-primary); cursor: pointer; }
.btn-load-more:disabled { opacity: 0.6; cursor: default; }
.tag-blue { background: #E8F3FF; color: #1890FF; }
.tag-red { background: #FFF1F0; color: #F5222D; }
.tag-yellow { background: #FFFBE6; color: #FAAD14; }
.tag-green { background: #F6FFED; color: var(--color-success); }
.tag-gray { background: #F5F5F5; color: var(--color-text-light-muted); }
.notif-unread-dot { width: 8px; height: 8px; background: var(--color-primary); border-radius: 50%; flex-shrink: 0; margin-top: 6px; }

.empty-state { text-align: center; padding: 80px 0; color: var(--color-text-light-muted); }
.empty-icon { font-size: 56px; margin-bottom: 16px; }
.empty-state p { margin: 0 0 6px; font-size: var(--font-size-lg); }
.empty-sub { font-size: var(--font-size-sm); }
</style>
