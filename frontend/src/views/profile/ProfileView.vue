<template>
  <div class="profile-page">
    <div class="page-header">
      <h1>个人中心</h1>
      <nav class="page-tabs" aria-label="个人中心">
        <button v-for="tab in tabs" :key="tab.key" :class="{active: activeTab === tab.key}"
          :aria-current="activeTab === tab.key ? 'page' : undefined" @click="switchTab(tab.key)">
          {{ tab.label }}
        </button>
      </nav>
    </div>

    <div v-if="activeTab === 'settings'" class="columns settings">
      <!-- 账号设置 -->
      <div class="settings-card">
        <h2 class="settings-title">账号设置</h2>
        <div class="settings-group">
          <label class="settings-label" for="profile-name">用户名</label>
          <div class="settings-row">
            <input id="profile-name" @keyup.enter="saveProfile" v-model.trim="settingsForm.username" class="settings-input" placeholder="输入用户名" />
            <button class="settings-btn" @click="saveProfile">保存</button>
          </div>
        </div>
        <div class="settings-group">
          <label class="settings-label" for="old-password">修改密码</label>
          <input id="old-password" autocomplete="current-password" v-model="settingsForm.oldPassword" type="password" class="settings-input" placeholder="旧密码" />
          <input v-model="settingsForm.newPassword" type="password" autocomplete="new-password" class="settings-input" aria-label="新密码" placeholder="新密码（至少6位）" style="margin-top:8px" />
          <input v-model="settingsForm.confirmPassword" type="password" autocomplete="new-password" class="settings-input" aria-label="确认新密码" placeholder="确认新密码" style="margin-top:8px" />
          <button class="settings-btn" style="margin-top:10px" @click="savePassword">修改密码</button>
        </div>
        <div class="settings-group">
          <label class="settings-label" for="profile-phone">手机号</label>
          <div class="settings-row">
            <input id="profile-phone" type="tel" inputmode="numeric" v-model="settingsForm.phone" class="settings-input" placeholder="输入新手机号" maxlength="11" />
            <button class="settings-btn" :disabled="sendingCode || codeCountdown > 0" @click="sendPhoneCode">
              {{ codeCountdown > 0 ? `${codeCountdown}s 后重发` : '发送验证码' }}
            </button>
          </div>
          <div class="settings-row" style="margin-top:8px">
            <input v-model="settingsForm.code" class="settings-input" aria-label="短信验证码" autocomplete="one-time-code" inputmode="numeric" placeholder="短信验证码" maxlength="6" />
            <button class="settings-btn" @click="savePhone">保存</button>
          </div>
          <p class="settings-hint">
            当前手机号：{{ originalPhone || '未绑定' }}，修改需要新手机号的短信验证码
          </p>
        </div>
      </div>
      <NotificationSettings />
    </div>
    <section v-else-if="activeTab === 'history'" class="card panel">
      <header class="bar">
        <h2>积分明细</h2>
        <span v-if="!loadingHistory && historyItems.length">本页收入 +{{ incomeTotal }}　支出 {{ expenseTotal }}</span>
        <router-link to="/profile?tab=store">积分商城 ›</router-link>
      </header>
      <el-skeleton v-if="loadingHistory" animated :rows="4"/>
      <button v-else-if="historyError" class="btn-secondary" @click="loadHistory()">明细加载失败，重试</button>
      <template v-else>
        <ScoreHistoryItem v-for="item in historyItems" :key="item.id" :item="item" />
        <div class="blank" v-if="!historyItems.length">
          <el-icon><Coin /></el-icon>暂无积分记录
          <router-link class="btn-secondary" to="/execution">去执行台</router-link>
        </div>
      </template>
      <div v-if="historyPage > 1 || hasNextPage" class="pager">
        <el-button round :disabled="loadingHistory || historyPage <= 1" @click="loadHistory(historyPage - 1)">上一页</el-button>
        第 {{ historyPage }} 页
        <el-button round :disabled="loadingHistory || !hasNextPage" @click="loadHistory(historyPage + 1)">下一页</el-button>
      </div>
    </section>
    <section v-else-if="activeTab === 'store'" class="card panel">
      <header class="bar">
        <h2>可用积分　<b>{{ availableScore ?? '—' }}</b></h2>
        <button v-if="availableScore === null && !loading" class="btn-secondary" @click="loadProfile">重新获取余额</button>
        <router-link to="/profile?tab=history">积分明细 ›</router-link>
      </header>
      <el-skeleton v-if="loadingStore" animated :rows="4"/>
      <button v-else-if="storeError" class="btn-secondary" @click="loadStore()">商品加载失败，重试</button>
      <template v-else>
        <div class="store-grid" v-if="storeProducts.length">
          <ScoreStoreCard v-for="product in storeProducts" :key="product.id"
            :product="product" :userScore="availableScore" :busy="redeeming" @redeem="handleRedeem" />
        </div>
        <div v-else class="blank"><el-icon><Present /></el-icon>暂无可兑换商品</div>
        <el-pagination v-if="storeTotal > storeSize" class="pager" layout="prev,pager,next" :total="storeTotal"
          :page-size="storeSize" :current-page="storePage" @current-change="loadStore"/>
      </template>
    </section>
    <el-skeleton v-else-if="loading" class="card panel" animated :rows="5"/>
    <div v-else-if="!profile" class="card panel blank">
      暂时无法读取成长档案
      <button class="btn-secondary" @click="loadProfile">重新加载</button>
    </div>
    <section v-else-if="activeTab === 'badges'" class="card panel">
      <BadgeWall :badges="profile.badges" @badge-click="selectedBadge = $event" />
    </section>
    <div v-else-if="activeTab === 'growth'" class="columns">
      <LevelProgress
        :username="username" :level="profile.level" :exp="profile.exp" :expToNext="profile.expToNext"
        :rank="profile.rank" :rankName="profile.rankName" :totalScore="profile.totalScore"
        :streakDays="profile.streakDays" :badgeCount="profile.unlockedBadges" :totalBadgeCount="profile.totalBadges"
      />
      <GrowthPanel show-teams/>
    </div>
    <template v-else>
      <ProfileOverview :username="username" :profile="profile" :balance="availableScore"
        :space="authStore.currentOrg?.name || '个人空间'" />
      <div class="columns overview">
        <RecentActivity :activities="profile.recentHistory" />
        <GrowthPanel />
      </div>
    </template>
    <BadgeModal v-if="selectedBadge" :badge="selectedBadge" @close="selectedBadge = null"/>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端个人中心页
 * - 用户信息展示
 * - 游戏化数据：等级、积分、徽章墙（组织空间下按当前组织统计）
 * - 积分明细、积分商城
 * - 账号与通知设置
 */
import { ref, onUnmounted, computed, reactive, watch } from 'vue'
import GrowthPanel from '@/components/gamification/GrowthPanel.vue'
import { useRoute, useRouter } from 'vue-router'
import { Coin, Present } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import NotificationSettings from './NotificationSettings.vue'
import {
  gamificationApi,
  type GamificationProfile, type Badge, type StoreProduct, type ScoreHistory
} from '@/api/gamification'
import { sendSmsCode, updatePassword, updatePhone, updateProfile } from '@/api/auth'

// Components
import ProfileOverview from '@/components/gamification/ProfileOverview.vue'
import RecentActivity from '@/components/gamification/RecentActivity.vue'
import BadgeWall from '@/components/gamification/BadgeWall.vue'
import BadgeModal from '@/components/gamification/BadgeModal.vue'
import LevelProgress from '@/components/gamification/LevelProgress.vue'
import ScoreHistoryItem from '@/components/gamification/ScoreHistoryItem.vue'
import ScoreStoreCard from '@/components/gamification/ScoreStoreCard.vue'

const HISTORY_PAGE_SIZE = 20
const storeSize = 12
const authStore = useAuthStore()
const tabs = [
  { key: 'overview', label: '概览' },
  { key: 'badges', label: '徽章墙' },
  { key: 'growth', label: '成长' },
  { key: 'history', label: '积分明细' },
  { key: 'store', label: '积分商城' },
  { key: 'settings', label: '设置' },
]
const route = useRoute()
const router = useRouter()
const activeTab = computed(() => tabs.find(t => t.key === route.query.tab)?.key || 'overview')
const orgId = authStore.currentOrgId // Layout 在切换空间时重建页面
const username = computed(() => authStore.userInfo?.username || '用户')
const profile = ref<GamificationProfile | null>(null)
const availableScore = ref<number | null>(null)
const selectedBadge = ref<Badge | null>(null)
const loading = ref(false)
const loadingHistory = ref(false)
const historyError = ref(false)
const loadingStore = ref(false)
const storeError = ref(false)
const redeeming = ref(false)
const storeProducts = ref<StoreProduct[]>([])
const storePage = ref(1)
const storeTotal = ref(0)
const historyItems = ref<ScoreHistory[]>([])
const historyPage = ref(1)
const hasNextPage = ref(false)
const incomeTotal = computed(() => historyItems.value.reduce((sum,h) => sum + Math.max(0,h.change),0))
const expenseTotal = computed(() => historyItems.value.reduce((sum,h) => sum + Math.min(0,h.change),0))

function switchTab(key: string) {
  router.push({ query: { ...route.query, tab: key === 'overview' ? undefined : key } })
}

async function loadProfile() {
  if (loading.value) return
  loading.value = true
  const [stats, wallet] = await Promise.all([
    gamificationApi.getProfile(orgId).catch(() => null),
    gamificationApi.getScore(orgId).catch(() => null),
  ])
  profile.value = stats
  availableScore.value = wallet?.code === 200 ? wallet.data?.balance ?? null : null
  loading.value = false
}

async function loadHistory(page = historyPage.value) {
  if (loadingHistory.value) return
  loadingHistory.value = true
  historyError.value = false
  try {
    const list = await gamificationApi.getScoreHistory(orgId, page, HISTORY_PAGE_SIZE)
    if (page > 1 && !list.length) {
      hasNextPage.value = false
      ElMessage.info('已到最后一页')
      return
    }
    historyItems.value = list
    historyPage.value = page
    hasNextPage.value = list.length === HISTORY_PAGE_SIZE
  } catch {
    historyError.value = true
  } finally {
    loadingHistory.value = false
  }
}

async function loadStore(page = storePage.value) {
  if (loadingStore.value) return
  loadingStore.value = true
  storeError.value = false
  try {
    const result = await gamificationApi.getStore(page, storeSize)
    storeProducts.value = result.records
    storePage.value = page
    storeTotal.value = result.total
  } catch {
    storeError.value = true
  } finally {
    loadingStore.value = false
  }
}

async function handleRedeem(product: StoreProduct) {
  if (redeeming.value || availableScore.value === null) return
  redeeming.value = true
  try {
    const confirmed = await ElMessageBox.confirm(
      '将使用 ' + product.price + ' 积分兑换「' + product.name + '」，兑换后剩余 ' + (availableScore.value - product.price) + ' 积分。',
      '确认兑换', { confirmButtonText: '确认兑换', cancelButtonText: '取消' }
    ).catch(() => false)
    if (!confirmed) return
    const result = await gamificationApi.redeem(product.id, orgId)
    if (!result.success) {
      ElMessage.error(result.message)
      return
    }
    availableScore.value = result.remainingScore ?? null
    ElMessage.success(result.message + '，剩余 ' + availableScore.value + ' 积分')
    await Promise.all([loadProfile(),loadStore()])
    if (activeTab.value === 'history') await loadHistory(1)
  } catch {
    ElMessage.error('兑换失败，请重试')
  } finally {
    redeeming.value = false
  }
}

watch(activeTab, tab => {
  selectedBadge.value = null
  if (tab === 'settings') return
  if (tab === 'history') { loadHistory(1); return }
  if (!profile.value || (tab === 'store' && availableScore.value === null)) loadProfile()
  if (tab === 'store') loadStore()
}, { immediate: true })

// ---------- 设置 ----------

const settingsForm = reactive({
  username: authStore.userInfo?.username || '',
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
  phone: '',
  code: '',
})
const originalPhone = ref(authStore.userInfo?.phone || '')
const sendingCode = ref(false)
const codeCountdown = ref(0)
let countdownTimer: ReturnType<typeof setInterval> | null = null

async function saveProfile() {
  if (!settingsForm.username.trim()) return ElMessage.warning('用户名不能为空')
  try {
    const res = await updateProfile(settingsForm.username)
    if (res.code === 200) { ElMessage.success('用户名已更新'); authStore.fetchMe() }
    else ElMessage.error(res.message || '更新失败')
  } catch (e: unknown) { ElMessage.error(e instanceof Error ? e.message : '更新失败') }
}

async function savePassword() {
  if (!settingsForm.oldPassword || !settingsForm.newPassword) return ElMessage.warning('请填写完整')
  if (settingsForm.newPassword.length < 6) return ElMessage.warning('新密码至少6位')
  if (settingsForm.newPassword !== settingsForm.confirmPassword) return ElMessage.warning('两次密码不一致')
  try {
    const res = await updatePassword(settingsForm.oldPassword, settingsForm.newPassword)
    if (res.code === 200) {
      ElMessage.success('密码已更新')
      settingsForm.oldPassword = ''
      settingsForm.newPassword = ''
      settingsForm.confirmPassword = ''
    } else {
      ElMessage.error(res.message || '修改失败')
    }
  } catch (e: unknown) { ElMessage.error(e instanceof Error ? e.message : '修改失败') }
}

async function sendPhoneCode() {
  if (!/^1[3-9]\d{9}$/.test(settingsForm.phone)) return ElMessage.warning('手机号格式不正确')
  if (settingsForm.phone === originalPhone.value) return ElMessage.warning('请输入新的手机号')
  sendingCode.value = true
  try {
    const res = await sendSmsCode(settingsForm.phone)
    if (res.code === 200) {
      ElMessage.success('验证码已发送')
      codeCountdown.value = 60
      if (countdownTimer) clearInterval(countdownTimer)
      countdownTimer = setInterval(() => {
        codeCountdown.value -= 1
        if (codeCountdown.value <= 0 && countdownTimer) {
          clearInterval(countdownTimer)
          countdownTimer = null
        }
      }, 1000)
    } else {
      // 发送过于频繁等业务提示：HTTP 仍为 200，需按返回码判断
      ElMessage.error(res.message || '发送失败')
    }
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '发送失败')
  } finally {
    sendingCode.value = false
  }
}

async function savePhone() {
  if (!/^1[3-9]\d{9}$/.test(settingsForm.phone)) return ElMessage.warning('手机号格式不正确')
  if (!settingsForm.code.trim()) return ElMessage.warning('请输入短信验证码')
  try {
    const res = await updatePhone(settingsForm.phone, settingsForm.code)
    if (res.code === 200) {
      ElMessage.success('手机号已更新')
      originalPhone.value = settingsForm.phone
      settingsForm.code = ''
      authStore.fetchMe()
    } else {
      ElMessage.error(res.message || '更新失败')
    }
  } catch (e: unknown) { ElMessage.error(e instanceof Error ? e.message : '更新失败') }
}

onUnmounted(() => {
  if (countdownTimer) clearInterval(countdownTimer)
})

</script>

<style scoped>
.columns {display:grid;grid-template-columns:minmax(0,1.08fr) minmax(0,1fr);gap:22px}
.overview {margin-top:22px}
.settings {align-items:start}
.panel {padding:26px}
.page-tabs button {font-size:14px;white-space:nowrap}
.bar,.pager {display:flex;align-items:center;gap:14px;flex-wrap:wrap}
.bar {margin-bottom:16px}
.bar h2 {font-size:18px}
.bar b,.bar a {color:var(--color-primary)}
.bar a {margin-left:auto}
.bar span,.pager {color:var(--color-text-secondary);font-size:14px}
.pager {margin-top:22px;justify-content:center}
.blank {display:flex;flex-direction:column;align-items:center;gap:18px;padding:54px 10px;color:var(--color-text-secondary)}
.blank .el-icon {font-size:36px;color:var(--color-primary)}
.store-grid {display:grid;grid-template-columns:repeat(auto-fill,minmax(min(190px,100%),1fr));gap:16px}
/* Settings */
.settings-card {
  background: var(--color-bg-elevated); border: 1px solid var(--color-border); border-radius: var(--radius-lg); padding: 24px;
}
.settings-title {
  font-size:20px;display:flex;align-items:center;min-height:40px;margin-bottom:18px;
}
.settings-group { margin-bottom: var(--space-xl); }
.settings-group:last-child { margin-bottom: 0; }
.settings-label {
  display: block; font-size: var(--font-size-sm); font-weight: 600; color: var(--color-text-secondary); margin-bottom: 8px;
}
.settings-input {
  width: 100%; height: 40px; padding: 0 14px;
  background: var(--color-bg-base); border: 1px solid var(--color-border); border-radius: 12px;
  color: var(--color-text-primary); font-size: var(--font-size-base); outline: none; box-sizing: border-box;
  transition: border-color var(--transition-normal);
}
.settings-input:focus { border-color: var(--color-primary); }
.settings-input::placeholder { color: var(--color-text-muted); }
select.settings-input { cursor: pointer; }
select.settings-input option { background: var(--color-bg-elevated); color: var(--color-text-primary); }
.settings-row { display: flex; gap: 10px; }
.settings-row .settings-input { flex: 1; }
.settings-btn {
  height: 40px; padding: 0 20px; background: #0769df; color: white;
  border: none; border-radius: 24px; font-size: var(--font-size-base); font-weight: 600;
  cursor: pointer; transition: var(--transition-normal); white-space: nowrap;
}
.settings-btn:hover { background: #4a6fee; }

.settings-hint {margin-top:8px;color:var(--color-text-secondary);font-size:13px}
.settings-input {min-width:0}
@media(max-width:960px){.columns{grid-template-columns:minmax(0,1fr)}}
@media(max-width:600px){
  .panel,.settings-card{padding:18px}
  #app .page-container .profile-page .page-tabs {display:grid;grid-template-columns:repeat(3,minmax(0,1fr));width:100%}
  #app .page-container .profile-page .page-tabs button {padding:8px 2px}
}
</style>
