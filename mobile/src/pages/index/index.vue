<template>
  <view class="container marine index-page">
    <view class="offline-tip" v-if="isOffline">
      <text>📴 当前离线，草稿暂存本地，网络恢复后自动同步</text>
    </view>

    <view class="draft-tip" v-if="hasPendingDrafts" @click="syncDrafts">
      <text>📤 有 {{ pendingDraftsCount }} 条待同步草稿，点击同步</text>
    </view>

    <view class="daily-header">
      <text>今日任务</text>
      <button class="mini-action" @click="goLibrary">＋ 发起执行</button>
    </view>
    <view v-if="focusTask" class="focus-task" @click="goExecute(focusTask)">
      <text class="state">{{ getStatusText(focusTask.status) }}</text>
      <text class="focus-name">{{ focusTask.sopTitle }}</text>
      <text v-if="focusTask.totalSteps">第 {{ focusTask.currentStep || 1 }} / {{ focusTask.totalSteps }} 步</text>
      <text class="start">{{ focusTask.status === 'pending' ? '开始执行' : '继续执行' }}　→</text>
      <view v-if="focusTask.totalSteps" class="orb">{{ getProgress(focusTask) }}%</view>
    </view>

    <view class="tabs">
      <view class="tab" :class="{ active: currentTab === 'pending' }" @click="switchTab('pending')">
        待执行({{ pendingList.length }})
      </view>
      <view class="tab" :class="{ active: currentTab === 'in_progress' }" @click="switchTab('in_progress')">
        执行中({{ inProgressList.length }})
      </view>
      <view class="tab" :class="{ active: currentTab === 'overdue' }" @click="switchTab('overdue')">
        逾期({{ overdueList.length }})
      </view>
    </view>

    <scroll-view
      scroll-y
      class="list-container"
      @refresherrefresh="onRefresh"
      :refresher-enabled="true"
      :refresher-triggered="refreshing"
    >
      <view v-if="currentList.length === 0" class="empty-state">
        <text class="icon">📋</text>
        <text>暂无{{ tabLabel }}任务</text>
      </view>

      <view
        v-for="item in currentList"
        :key="item.id"
        class="card"
        @click="goExecute(item)"
      >
        <view class="card-header">
          <text class="title">{{ item.sopTitle || 'SOP' }}</text>
          <text class="tag" :class="getStatusTagClass(item.status)">
            {{ getStatusText(item.status) }}
          </text>
        </view>

        <view class="card-body">
          <view class="info-row">
            <text class="label">{{ item.kind === 'instance' ? '周期' : '类型' }}：</text>
            <text class="value">{{ item.periodText }}</text>
          </view>
          <view class="info-row" v-if="item.currentStep">
            <text class="label">进度：</text>
            <text class="value">第 {{ item.currentStep }} / {{ item.totalSteps || 0 }} 步</text>
          </view>
        </view>

        <view class="card-footer">
          <view class="progress-bar">
            <view class="progress-fill" :style="{ width: getProgress(item) + '%' }"></view>
          </view>
          <text class="progress-text">{{ getProgress(item) }}%</text>
        </view>
      </view>
    </scroll-view>
  </view>
</template>

<script>


/**
 * 移动端首页 - 任务列表
 * 汇总两类任务：
 * - 周期实例（按日 / 周 / 月自动生成）
 * - 执行单（派发给我的、我自己发起的单次执行）
 * 三个 Tab：待执行 / 执行中 / 逾期，支持下拉刷新、离线提示与草稿同步
 */
import api, { recordsOf } from '../../api'
import { useAuthStore } from '../../store/auth'
import { useDraftStore } from '../../store/draft'
import { checkNetwork, onNetworkChange } from '../../common/utils'

/**
 * 周期实例被激活时会生成一条对应的执行单（instanceId 指向该实例），两者是同一个任务，只保留实例。
 * 关联字段上线之前激活的实例没有 instanceId，对这部分历史数据按"同一 SOP 且开始时间相近"识别。
 */
const LINK_WINDOW_MS = 2 * 60 * 1000
const PAGE_SIZE = 50

const STATUS_TEXT = {
  pending: '待执行',
  in_progress: '执行中',
  completed: '已完成',
  overdue: '已逾期',
  abnormal: '异常处理中'
}

function toMs(dateStr) {
  if (!dateStr) return 0
  const t = new Date(dateStr).getTime()
  return isNaN(t) ? 0 : t
}

export default {
  data() {
    return {
      allTasks: [],
      // 以派发方式收到的执行单 ID
      dispatchedIds: new Set(),
      currentTab: 'pending',
      refreshing: false,
      isOffline: false,
      hasPendingDrafts: false,
      pendingDraftsCount: 0,
      _isRefreshing: false // 内部标记，避免并发加载互相覆盖
    }
  },

  computed: {
    focusTask() {
      return this.inProgressList.find(t => t.status === 'in_progress') || this.pendingList[0]
    },
    pendingList() {
      return this.allTasks.filter(t => t.status === 'pending')
    },
    // 上报了异常的任务在处理完成前不能继续，并入"执行中"提示用户
    inProgressList() {
      return this.allTasks.filter(t => t.status === 'in_progress' || t.status === 'abnormal')
    },
    overdueList() {
      return this.allTasks.filter(t => t.status === 'overdue')
    },
    currentList() {
      if (this.currentTab === 'pending') return this.pendingList
      if (this.currentTab === 'in_progress') return this.inProgressList
      if (this.currentTab === 'overdue') return this.overdueList
      return []
    },
    tabLabel() {
      const map = { pending: '待执行', in_progress: '执行中', overdue: '逾期' }
      return map[this.currentTab] || ''
    }
  },

  onLoad() {
    this.checkNetworkStatus()
    // UniApp 的 onNetworkStatusChange 没有 off 方法，只在页面第一次加载时注册一次
    if (!this._networkRegistered) {
      this._networkRegistered = true
      this._networkChangeCallback = (isConnected) => {
        this.isOffline = !isConnected
        if (isConnected && this.hasPendingDrafts) {
          this.syncDrafts()
        }
      }
      onNetworkChange(this._networkChangeCallback)
    }
  },

  onShow() {
    // 每次回到首页都刷新：从执行页返回后需要立即反映最新状态
    if (!this._isRefreshing) {
      this.loadData()
    }
  },

  onPullDownRefresh() {
    this.loadData()
  },

  methods: {
    async loadData() {
      const auth = useAuthStore()
      if (!auth.isLoggedIn) return

      this._isRefreshing = true
      try {
        const [instRes, execRes, dispatchRes] = await Promise.all([
          api.instance.myInstances('', 1, PAGE_SIZE),
          api.execution.my(1, PAGE_SIZE).catch(() => null),
          api.dispatch.received().catch(() => null)
        ])
        // 派发给我的任务，用于标注"组织派发"
        this.dispatchedIds = new Set(
          (dispatchRes && dispatchRes.code === 200 && Array.isArray(dispatchRes.data) ? dispatchRes.data : [])
            .map(d => d.executionId).filter(Boolean)
        )
        this.allTasks = this.mergeTasks(recordsOf(instRes), execRes ? recordsOf(execRes) : [])
        this.fillDisplayFields(this.allTasks)

        const draftStore = useDraftStore()
        this.hasPendingDrafts = draftStore.hasPendingDrafts
        this.pendingDraftsCount = draftStore.pendingCount
      } catch (e) {
        console.error('加载数据失败:', e)
      } finally {
        uni.stopPullDownRefresh()
        this.refreshing = false
        this._isRefreshing = false
      }
    },

    /**
     * 合并周期实例与执行单，并按时间倒序排列
     */
    mergeTasks(instances, executions) {
      const inst = instances
        .filter(i => i.status !== 'cancelled')
        .map(i => ({ ...i, kind: 'instance', startedAtMs: toMs(i.startedAt) }))
      const execs = executions
        .filter(e => e.status !== 'cancelled')
        .map(e => ({ ...e, kind: 'execution', startedAtMs: toMs(e.startedAt) }))

      const standaloneExecs = execs.filter(e => {
        if (e.instanceId) return false
        if (!e.startedAtMs) return true
        const linkedToInstance = inst.some(
          i => i.sopId === e.sopId && i.startedAtMs && Math.abs(i.startedAtMs - e.startedAtMs) < LINK_WINDOW_MS
        )
        return !linkedToInstance
      })

      return [...inst, ...standaloneExecs].sort((a, b) => toMs(b.createdAt) - toMs(a.createdAt))
    },

    /**
     * 补展示字段：标题 / 步骤数已由后端列表接口填充（消除 N+1），前端只算周期文案
     */
    goExecute(item) {
      const query = item.kind === 'instance'
        ? 'instanceId=' + item.id + '&sopId=' + item.sopId
        : 'executionId=' + item.id
      uni.navigateTo({ url: '/pages/execute/execute?' + query })
    },

    goLibrary() {
      uni.navigateTo({ url: '/pages/library/library' })
    },

    switchTab(tab) {
      this.currentTab = tab
    },

    fillDisplayFields(tasks) {
      tasks.forEach((t) => {
        if (t.kind === 'instance') {
          t.periodText = this.formatPeriod(t)
        } else {
          t.periodText = this.dispatchedIds.has(t.id) ? '组织派发' : '单次执行'
        }
        if (!t.sopTitle) t.sopTitle = 'SOP'
        t.totalSteps = t.stepCount || 0
      })
    },


    onRefresh() {
      this.refreshing = true
      this.loadData()
    },

    async syncDrafts() {
      const draftStore = useDraftStore()
      await draftStore.syncAll()
      this.hasPendingDrafts = draftStore.hasPendingDrafts
      this.pendingDraftsCount = draftStore.pendingCount
      this.loadData()
    },

    async checkNetworkStatus() {
      this.isOffline = !(await checkNetwork())
    },

    getProgress(task) {
      if (!task.currentStep || !task.totalSteps) return 0
      // 进行中 / 异常状态下 currentStep 指向下一个待完成的步骤
      const done = task.status === 'completed' ? task.currentStep : task.currentStep - 1
      return Math.round((Math.max(0, done) / task.totalSteps) * 100)
    },

    formatPeriod(task) {
      if (!task.periodStart || !task.periodEnd) return ''
      const s = new Date(task.periodStart)
      const e = new Date(task.periodEnd)
      if (isNaN(s.getTime()) || isNaN(e.getTime())) return ''
      const fmt = (d) => `${d.getMonth() + 1}/${d.getDate()}`
      return `${fmt(s)} ~ ${fmt(e)}`
    },

    getStatusText(status) {
      return STATUS_TEXT[status] || status
    },

    getStatusTagClass(status) {
      const map = { pending: 'tag-pending', in_progress: 'tag-progress', abnormal: 'tag-overdue', completed: 'tag-completed', overdue: 'tag-overdue' }
      return map[status] || ''
    }
  }
}
</script>


<style scoped>
.container { min-height: 100vh; background: #F5F5F5; }
.offline-tip { background: #FFF7E6; color: #FA8C16; padding: 16rpx 30rpx; font-size: 24rpx; text-align: center; }
.draft-tip { background: #E6F7FF; color: #1890FF; padding: 16rpx 30rpx; font-size: 24rpx; text-align: center; }
.tabs { display: flex; background: #FFFFFF; padding: 0 30rpx; border-bottom: 1px solid #E5E5E5; }
.tab { flex: 1; height: 88rpx; line-height: 88rpx; text-align: center; font-size: 28rpx; color: #666; position: relative; }
.tab.active { color: #0067DC; font-weight: bold; }
.tab.active::after { content: ''; position: absolute; bottom: 0; left: 50%; transform: translateX(-50%); width: 60rpx; height: 4rpx; background: #0067DC; border-radius: 2rpx; }
.list-container {
  height: calc(100vh - 88rpx - 80rpx - constant(safe-area-inset-bottom));
  height: calc(100vh - 88rpx - 80rpx - env(safe-area-inset-bottom));
  padding: 20rpx 30rpx;
  padding-bottom: calc(20rpx + constant(safe-area-inset-bottom));
  padding-bottom: calc(20rpx + env(safe-area-inset-bottom));
}
.card { background: #FFFFFF; border-radius: 16rpx; padding: 30rpx; margin-bottom: 20rpx; box-shadow: 0 2rpx 8rpx rgba(0,0,0,0.05); }
.card-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 20rpx; }
.title { font-size: 32rpx; font-weight: bold; color: #333; flex: 1; margin-right: 20rpx; }
.tag { padding: 6rpx 16rpx; border-radius: 20rpx; font-size: 22rpx; }
.tag-pending { background: #FFF7E6; color: #FA8C16; }
.tag-progress { background: #E6F7FF; color: #1890FF; }
.tag-completed { background: #F6FFED; color: #52C41A; }
.tag-overdue { background: #FFF1F0; color: #F5222D; }
.card-body { margin-bottom: 20rpx; }
.info-row { display: flex; font-size: 26rpx; margin-bottom: 10rpx; }
.label { color: #999; width: 140rpx; }
.value { color: #333; flex: 1; }
.card-footer { display: flex; align-items: center; gap: 20rpx; }
.progress-bar { flex: 1; height: 8rpx; background: #E5E5E5; border-radius: 4rpx; }
.progress-fill { height: 100%; background: linear-gradient(90deg, #0067DC, #3191ff); border-radius: 4rpx; transition: width 0.3s; }
.progress-text { font-size: 24rpx; color: #999; width: 70rpx; text-align: right; }
.empty-state { display: flex; flex-direction: column; align-items: center; justify-content: center; padding: 150rpx 0; color: #999; }
.empty-state .icon { font-size: 120rpx; margin-bottom: 20rpx; }

 .daily-header {display:flex;align-items:center;justify-content:space-between;margin:20rpx 32rpx;font-size:44rpx;font-weight:700}
.mini-action {background:#ffffffbd;color:#0064d9;font-size:26rpx;border-radius:50rpx;margin:0;line-height:80rpx}
.focus-task {position:relative;margin:0 30rpx 26rpx;padding:34rpx 200rpx 34rpx 34rpx;border-radius:42rpx;background:#f9fcff url('../../static/waves.svg') center/100% 100% no-repeat;box-shadow:0 14rpx 42rpx #17498816;font-size:25rpx;flex-shrink:0}
.focus-name {display:block;font-size:36rpx;font-weight:700;margin:18rpx 0 6rpx;overflow-wrap:anywhere}
.state,.start {border-radius:42rpx;background:#e1eeff;color:#065cc9;padding:6rpx 18rpx}
.start {display:table;background:#0067de;color:white;margin-top:30rpx;padding:21rpx 30rpx;font-weight:600}
.orb {position:absolute;right:38rpx;top:35%;width:130rpx;height:130rpx;line-height:130rpx;text-align:center;font-size:36rpx;font-weight:bold;color:white;border-radius:50%;background:#1965e4af;border:6rpx solid #fffb;box-shadow:0 8rpx 40rpx #11438c38,inset 0 0 16rpx #fff9;backdrop-filter:blur(20rpx)}
</style>
