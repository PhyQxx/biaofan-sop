<template>
  <div class="leaderboard-page">
    <div class="page-header">
      <h1>积分排行榜</h1>
      <div class="lb-range">{{ periodLabel }} · {{ scopeLabel }}</div>
    </div>

    <div class="lb-toolbar">
      <!-- 周期：周榜 / 月榜 / 总榜 -->
      <div class="lb-tabs">
        <button
          v-for="p in periods"
          :key="p.key"
          class="lb-tab"
          :class="{ active: period === p.key }"
          @click="switchPeriod(p.key)"
        >
          {{ p.label }}
        </button>
      </div>
      <router-link v-if="currentOrg" to="/profile?tab=growth" class="btn-secondary">团队竞赛 ›</router-link>
      <!-- 空间切换：个人空间 / 当前组织 -->
      <div class="lb-tabs" v-if="currentOrg">
        <button
          class="lb-tab"
          :class="{ active: scope === 'personal' }"
          @click="switchScope('personal')"
        >
          个人空间
        </button>
        <button
          class="lb-tab"
          :class="{ active: scope === 'org' }"
          @click="switchScope('org')"
        >
          {{ currentOrg.name }}
        </button>
      </div>
    </div>

    <!-- Loading -->
    <div class="loading-state" v-if="loading">
      <div class="loading-spinner"></div>
    </div>

    <div v-if="!loading">
      <!-- Top3 -->
      <div class="top3-section" v-if="items.length">
        <LeaderboardTop3
          v-for="item in items.slice(0, 3)"
          :key="item.userId"
          :item="item"
        />
      </div>

      <!-- 第 4 名起 -->
      <div class="lb-list">
        <LeaderboardCard
          v-for="item in items.slice(3)"
          :key="item.userId"
          :item="item"
        />
      </div>

      <!-- My Rank -->
      <div class="my-rank-section" v-if="myItem">
        <div class="my-rank-label">我的排名</div>
        <div class="my-rank-card">
          <div class="my-rank-info">
            <span class="my-rank-num">第 {{ myItem.rank }} 名</span>
            <span class="my-rank-count">{{ myItem.score }} 积分{{ period === 'all' ? '' : `（${periodLabel}获得）` }}</span>
          </div>
          <div class="my-rank-percent">Lv.{{ myItem.level }} · {{ myItem.rankTitle }}</div>
        </div>
      </div>

      <div class="empty-state" v-if="!items.length">
        <span>📊</span>
        <p>{{ scope === 'org' && currentOrg ? `${currentOrg.name} 暂无排行数据` : '暂无排行数据' }}，完成 SOP 执行即可获得积分</p>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端积分排行榜
 * - 周期：周榜、月榜统计周期内新获得的积分，总榜为累计积分
 * - 个人空间：个人空间总榜；组织空间：该组织的独立榜单
 * - 排行榜 Top3 特殊展示，其余以卡片列表展示
 */
import { ref, computed, onMounted, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { gamificationApi, type LeaderboardItem } from '@/api/gamification'
import LeaderboardTop3 from '@/components/gamification/LeaderboardTop3.vue'
import LeaderboardCard from '@/components/gamification/LeaderboardCard.vue'

type Scope = 'personal' | 'org'
type Period = 'day' | 'week' | 'month' | 'all'

const periods: { key: Period; label: string }[] = [
  { key: 'day', label: '日榜' },
  { key: 'week', label: '周榜' },
  { key: 'month', label: '月榜 · 本赛季' },
  { key: 'all', label: '总榜' },
]
const PERIOD_LABELS: Record<Period, string> = { week: '本周', day: '今日', month: '本月', all: '累计' }

const authStore = useAuthStore()
const period = ref<Period>('week')
const scope = ref<Scope>(authStore.currentOrgId ? 'org' : 'personal')
const items = ref<LeaderboardItem[]>([])
const loading = ref(false)

const currentOrg = computed(() => authStore.currentOrg)
const orgId = computed(() => (scope.value === 'org' ? authStore.currentOrgId : null))
const scopeLabel = computed(() =>
  scope.value === 'org' && currentOrg.value ? currentOrg.value.name : '个人空间'
)
const periodLabel = computed(() => PERIOD_LABELS[period.value])
const myItem = computed(() => items.value.find(i => i.isMe))

function switchScope(target: Scope) {
  if (scope.value === target) return
  scope.value = target
  loadLeaderboard()
}

function switchPeriod(target: Period) {
  if (period.value === target) return
  period.value = target
  loadLeaderboard()
}

let requestId = 0
async function loadLeaderboard() {
  const id = ++requestId
  loading.value = true
  try {
    const list = await gamificationApi.getLeaderboard(period.value, orgId.value)
    if (id !== requestId) return
    const myUserId = authStore.userInfo?.id
    items.value = list.map(item => ({ ...item, isMe: item.userId === myUserId }))
  } catch {
    if (id !== requestId) return
    items.value = []
    ElMessage.error('加载排行榜失败')
  } finally {
    if (id === requestId) loading.value = false
  }
}

onMounted(loadLeaderboard)

// 切换组织空间后跟随切换
watch(() => authStore.currentOrgId, (org) => {
  scope.value = org ? 'org' : 'personal'
  loadLeaderboard()
})
</script>

<style scoped>
.leaderboard-page {
  padding: 0;
}
.page-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: var(--space-xl); }
.page-header h1 { font-size: var(--font-size-4xl); font-weight: 700; color: var(--color-text-primary); }
.lb-range { font-size: var(--font-size-sm); color: var(--color-text-secondary); }
.lb-tabs {
  display: flex; gap: 6px; margin-bottom: var(--space-2xl); flex-wrap: wrap;
  background: var(--color-bg-elevated); border-radius: 10px; padding: 6px;
  border: 1px solid var(--color-border);
}
.lb-tab {
  padding: 7px 14px; background: transparent; border: none;
  color: var(--color-text-secondary); border-radius: var(--radius-md); cursor: pointer;
  font-size: var(--font-size-sm); transition: var(--transition-normal); white-space: nowrap;
}
.lb-tab:hover { background: var(--color-bg-surface); color: var(--color-text-primary); }
.lb-tab.active { background: var(--color-primary); color: white; font-weight: 600; }
.loading-state { display: flex; justify-content: center; padding: 40px; }
.loading-spinner {
  width: 36px; height: 36px; border: 3px solid var(--color-border);
  border-top-color: var(--color-primary); border-radius: 50%;
  animation: spin 0.8s linear infinite;
}
@keyframes spin { to { transform: rotate(360deg); } }
.lb-toolbar { display: flex; justify-content: space-between; align-items: center; gap: 12px; margin-bottom: var(--space-2xl); flex-wrap: wrap; }
.lb-toolbar .lb-tabs { margin-bottom: 0; }
.top3-section { display:grid;grid-template-columns:repeat(auto-fit,minmax(min(220px,100%),1fr));gap:16px; margin-bottom: var(--space-lg); }
.lb-list { display: flex; flex-direction: column; gap: 8px; margin-bottom: var(--space-xl); }
.my-rank-section { margin-top: var(--space-xl); }
.my-rank-label { font-size: var(--font-size-sm); color: var(--color-text-secondary); margin-bottom: 8px; font-weight: 600; }
.my-rank-card {
  background: rgba(91, 127, 255, 0.08);
  border: 1px solid rgba(91, 127, 255, 0.3);
  border-left: 3px solid var(--color-primary);
  border-radius: var(--radius-md);
  padding: 14px 18px;
  animation: my-pulse 2.5s ease-in-out infinite;
}
@keyframes my-pulse {
  0%, 100% { box-shadow: 0 0 0 rgba(91, 127, 255, 0); }
  50% { box-shadow: 0 0 12px rgba(91, 127, 255, 0.15); }
}
.my-rank-info { display: flex; align-items: center; gap: 14px; margin-bottom: 4px; }
.my-rank-num { font-size: var(--font-size-3xl); font-weight: 800; color: var(--color-primary); font-family: 'DIN Alternate', monospace; }
.my-rank-count { font-size: var(--font-size-base); color: var(--color-text-secondary); }
.my-rank-percent { font-size: var(--font-size-sm); color: var(--color-primary); font-weight: 600; }
.empty-state { text-align: center; padding: 48px; color: var(--color-text-secondary); }
.empty-state span { font-size: 40px; display: block; margin-bottom: 8px; }
.empty-state p { font-size: var(--font-size-base); }
</style>
