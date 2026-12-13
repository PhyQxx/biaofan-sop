<template>
  <view class="container marine library-page">
    <view class="tabs">
      <view class="tab" :class="{ active: currentTab === 'library' }" @click="switchTab('library')">
        SOP 库
      </view>
      <view class="tab" :class="{ active: currentTab === 'dispatch' }" @click="switchTab('dispatch')">
        派发给我的
      </view>
    </view>

    <input v-if="currentTab === 'library'" v-model="query" class="find-flow" placeholder="搜索已加载的流程" />
    <scroll-view scroll-y class="list-container" @refresherrefresh="onRefresh" :refresher-enabled="true" :refresher-triggered="refreshing">
      <!-- SOP 库 -->
      <template v-if="currentTab === 'library'">
        <view v-if="!loading && visibleSops.length === 0" class="empty-state">
          <text class="icon">📚</text>
          <text>{{ query ? '当前列表没有匹配的流程' : '暂无可执行的 SOP' }}</text>
        </view>

        <view v-for="sop in visibleSops" :key="sop.id" class="card" @click="startSop(sop)">
          <view class="card-header">
            <text class="title">{{ sop.title }}</text>
            <text class="tag tag-blue">{{ sop.category || '通用' }}</text>
          </view>
          <view class="card-body">
            <text class="desc">{{ sop.description || '暂无描述' }}</text>
            <text class="meta">共 {{ stepCountOf(sop) }} 步 · 点击开始执行</text>
          </view>
        </view>
        <button v-if="sops.length < total" class="more" :disabled="loading" @click="loadMore">
          {{ loading ? '加载中…' : '加载更多流程' }}
        </button>
      </template>

      <!-- 派发给我的 -->
      <template v-else>
        <view v-if="!loading && dispatches.length === 0" class="empty-state">
          <text class="icon">📥</text>
          <text>暂无派发任务</text>
        </view>

        <view v-for="d in dispatches" :key="d.id" class="card" @click="openDispatch(d)">
          <view class="card-header">
            <text class="title">{{ d.sopTitle || 'SOP' }}</text>
            <text class="tag" :class="statusClass(d.executionStatus)">
              {{ statusText(d.executionStatus) }}
            </text>
          </view>
          <view class="card-body">
            <text class="meta">派发人：{{ d.dispatcherName || '-' }} · {{ formatDate(d.dispatchedAt) }}</text>
            <text class="meta" v-if="d.deadline">截止：{{ formatDate(d.deadline) }}</text>
            <text class="link">点击查看 / 执行 ></text>
          </view>
        </view>
      </template>
    </scroll-view>
  </view>
</template>

<script>


/**
 * 移动端 SOP 库 + 派发页
 * - SOP 库：浏览对我可见的已发布 SOP，一键开始执行
 * - 派发给我的：组织派发的任务列表，点击直达执行
 */
import api, { recordsOf } from '../../api'

const STATUS_TEXT = {
  pending: '待开始', in_progress: '进行中', completed: '已完成',
  overdue: '已逾期', abnormal: '异常处理中', cancelled: '已终止',
}

export default {
  data() {
    return {
      query: '',
      currentTab: 'library',
      sops: [],
      page: 1,
      total: 0,
      dispatches: [],
      loading: false,
      refreshing: false,
      starting: false
    }
  },

  computed: {
    visibleSops() {
      return this.sops.filter(sop => (sop.title || '').includes(this.query.trim()))
    }
  },
  onShow() {
    this.loadData()
  },

  onPullDownRefresh() {
    this.loadData()
  },

  methods: {
    switchTab(tab) {
      this.currentTab = tab
    },

    async loadData() {
      this.loading = true
      try {
        const [tplRes, dispatchRes] = await Promise.all([
          api.sop.listTemplates({ page: 1, pageSize: 50 }).catch(() => null),
          api.dispatch.received().catch(() => null)
        ])
        // /api/sop/templates 返回对当前用户可见的已发布 SOP（个人 + 组织）
        this.page = 1
        this.total = tplRes?.data?.total || 0
        this.sops = recordsOf(tplRes)
        this.dispatches = dispatchRes && dispatchRes.code === 200 && Array.isArray(dispatchRes.data)
          ? dispatchRes.data : []
      } catch (e) {
        console.error('加载数据失败:', e)
      } finally {
        uni.stopPullDownRefresh()
        this.refreshing = false
        this.loading = false
      }
    },

    async loadMore() {
      if (this.loading) return
      this.loading = true
      try {
        const result = await api.sop.listTemplates({ page: this.page + 1, pageSize: 50 })
        this.sops.push(...recordsOf(result))
        this.total = result.data.total
        this.page++
      } catch { /* 请求层已提示 */ }
      finally { this.loading = false }
    },

    stepCountOf(sop) {
      try {
        const steps = (sop.content && sop.content !== 'null') ? JSON.parse(sop.content) : []
        return Array.isArray(steps) ? steps.length : 0
      } catch (e) {
        return 0
      }
    },

    /**
     * 开始执行：已有未完成的执行单会直接返回，跳到执行页
     */
    startSop(sop) {
      if (this.starting) return
      uni.showModal({
        title: '开始执行',
        content: `确认开始执行「${sop.title}」？`,
        success: async (res) => {
          if (!res.confirm) return
          this.starting = true
          uni.showLoading({ title: '启动中...' })
          try {
            const r = await api.execution.start(sop.id)
            if (r.code === 200 && r.data && r.data.id) {
              uni.navigateTo({ url: `/pages/execute/execute?executionId=${r.data.id}` })
            } else {
              uni.showToast({ title: r.message || '启动失败', icon: 'none' })
            }
          } catch (e) {
            // 请求层已提示
          } finally {
            uni.hideLoading()
            this.starting = false
          }
        }
      })
    },

    openDispatch(d) {
      if (!d.executionId) return
      uni.navigateTo({ url: `/pages/execute/execute?executionId=${d.executionId}` })
    },

    onRefresh() {
      this.refreshing = true
      this.loadData()
    },

    statusText(status) {
      return STATUS_TEXT[status] || status || '-'
    },

    statusClass(status) {
      const map = { pending: 'tag-gray', in_progress: 'tag-blue', completed: 'tag-green', overdue: 'tag-red', abnormal: 'tag-red', cancelled: 'tag-gray' }
      return map[status] || 'tag-gray'
    },

    formatDate(d) {
      if (!d) return '-'
      return d.replace('T', ' ').substring(0, 16)
    }
  }
}
</script>

<style scoped>
.more {font-size:28rpx;color:#0065d4;background:#fff;border-radius:46rpx;margin-bottom:30rpx}
.container {
  min-height: 100vh;
  background: #F5F5F5;
  display: flex;
  flex-direction: column;
}

.tabs {
  display: flex;
  background: #FFFFFF;
  border-bottom: 1rpx solid #E5E5E5;
}

.tab {
  flex: 1;
  text-align: center;
  padding: 24rpx 0;
  font-size: 28rpx;
  color: #666;
}

.tab.active {
  color: #0067DC;
  font-weight: bold;
  border-bottom: 4rpx solid #0067DC;
}

.list-container {
  flex: 1;
}

.card {
  background: #FFFFFF;
  border-radius: 12rpx;
  padding: 24rpx;
  margin: 20rpx 30rpx 0;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.05);
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12rpx;
}

.title {
  font-size: 30rpx;
  font-weight: bold;
  color: #333;
  flex: 1;
  margin-right: 16rpx;
}

.tag {
  padding: 4rpx 16rpx;
  border-radius: 16rpx;
  font-size: 22rpx;
  white-space: nowrap;
}

.tag-blue {
  background: #E8F3FF;
  color: #0067DC;
}

.tag-green { background: #E9F9EE; color: #52C41A; }
.tag-red { background: #FFECE8; color: #F5222D; }
.tag-gray { background: #F0F1F5; color: #666; }

.card-body {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}

.desc {
  font-size: 26rpx;
  color: #666;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.meta {
  font-size: 24rpx;
  color: #999;
}

.link {
  font-size: 24rpx;
  color: #0067DC;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 160rpx 0;
  gap: 16rpx;
}

.empty-state .icon {
  font-size: 72rpx;
}

.empty-state text {
  font-size: 28rpx;
  color: #999;
}
</style>
