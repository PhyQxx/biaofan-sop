<template>
  <section class="profile-overview">
    <div class="voyage">
      <div class="portrait">{{ Array.from(username)[0] }}</div>
      <div class="identity">
        <div class="name-row">
          <h2>{{ username }}</h2>
          <span class="level">Lv.{{ profile.level }} · {{ profile.rankName }}</span>
          <router-link to="/profile?tab=settings" aria-label="编辑个人资料" title="编辑个人资料">
            <el-icon><EditPen /></el-icon>
          </router-link>
        </div>
        <div class="space">{{ space }}<span v-if="last">最近活跃 {{ last }}</span></div>
        <router-link class="exp" to="/profile?tab=growth">
          <span>成长进度</span>
          <strong>{{ profile.exp }} / {{ profile.expToNext }} EXP</strong>
          <div class="track"><div :style="{ width: progress + '%' }"></div></div>
        </router-link>
      </div>
    </div>
    <div class="metrics">
      <router-link v-for="metric in metrics" :key="metric.label" :to="'/profile?tab=' + metric.tab">
        <el-icon :class="metric.tone"><component :is="metric.icon" /></el-icon>
        <div>
          <span>{{ metric.label }}</span>
          <div class="value">{{ metric.value }}<small>{{ metric.suffix }}</small></div>
        </div>
        <el-icon class="arrow"><ArrowRight /></el-icon>
      </router-link>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { ArrowRight, Calendar, Coin, EditPen, Medal, Wallet } from '@element-plus/icons-vue'
import type { GamificationProfile } from '@/api/gamification'

const props = defineProps<{
  username: string
  space: string
  profile: GamificationProfile
  balance: number | null
}>()
const last = computed(() => {
  const date = new Date(props.profile.lastActiveAt || '')
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleString('zh-CN', {
    month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit'
  })
})
const progress = computed(() => Math.max(0, Math.min(props.profile.expProgress || 0, 100)))
const metrics = computed(() => [
  { label: '可用积分', value: props.balance ?? '—', tab: 'store', icon: Wallet, tone: 'blue' },
  { label: '累计积分', value: props.profile.totalScore, tab: 'history', icon: Coin, tone: 'orange' },
  { label: '已获徽章', value: props.profile.unlockedBadges, suffix: '/ ' + props.profile.totalBadges, tab: 'badges', icon: Medal, tone: 'purple' },
  { label: '连续签到', value: props.profile.streakDays, suffix: '天', tab: 'growth', icon: Calendar, tone: 'green' },
])
</script>

<style scoped>
.profile-overview {overflow:hidden}
.voyage {position:relative;display:flex;gap:22px;align-items:center;min-height:184px;padding:26px 34px;background:linear-gradient(110deg,var(--color-bg-elevated),var(--color-primary-light))}
.voyage::before {content:"";position:absolute;inset:0;background:url('/profile-voyage.svg') right bottom/auto 100% no-repeat;pointer-events:none}
.dark-mode .voyage::before {opacity:.55}
.portrait {position:relative;flex:none;display:grid;place-items:center;width:84px;height:84px;font-size:34px;font-weight:600;color:white;border-radius:50%;background:linear-gradient(150deg,#68c2ff,#1277f9 52%,#2254ce);border:4px solid white;box-shadow:0 5px 16px #245eb426}
.identity {position:relative;width:min(395px,47%)}
.name-row,.space,.exp {display:flex;align-items:center;gap:12px;flex-wrap:wrap}
h2 {font-size:24px;line-height:1.3;overflow-wrap:anywhere}
.level {color:var(--color-primary);background:var(--color-primary-light);border-radius:20px;padding:4px 11px;font-size:13px;font-weight:600}
.name-row a {display:grid;place-items:center;color:var(--color-text-secondary);font-size:18px;padding:5px;border-radius:50%}
.name-row a:hover {color:var(--color-primary);background:var(--color-primary-light)}
.space,.exp,.metrics span,small {color:var(--color-text-secondary);font-size:13px}
.space {margin-top:5px;overflow-wrap:anywhere}
.space span {border-left:1px solid var(--color-border);padding-left:12px}
.exp {margin-top:16px;gap:7px;justify-content:space-between}
.exp strong,.exp:hover {color:var(--color-primary)}
.track {width:100%;height:7px;border-radius:6px;background:#729bce30}
.track div {height:100%;border-radius:inherit;background:linear-gradient(90deg,#55b3ff,#0168ed)}
.metrics {display:grid;grid-template-columns:repeat(4,minmax(0,1fr));padding:14px 8px}
.metrics a {position:relative;padding:8px clamp(12px,2vw,28px);display:flex;gap:14px;align-items:center;border-radius:14px}
.metrics a:hover {background:var(--color-primary-subtle)}
.metrics a+a::before {content:"";position:absolute;left:0;width:1px;height:50%;background:var(--color-border)}
.metrics a>.el-icon:first-child {width:44px;height:44px;font-size:23px;border-radius:14px}
.blue {color:#0068da;background:#e3f1ff}
.orange {color:#bd6902;background:#fff1d8}
.purple {color:#7250dc;background:#eeeaff}
.green {color:#078069;background:#dcf8f1}
.arrow {margin-left:auto;color:var(--color-text-muted)}
.metrics a:hover .arrow {color:var(--color-primary)}
.value {font-size:25px;font-weight:700;line-height:1.3;overflow-wrap:anywhere;font-variant-numeric:tabular-nums}
small {margin-left:6px;font-weight:500}
@media(max-width:1120px){.voyage::before{background-size:49% auto}.identity{width:42%}.metrics a{padding:8px 14px;gap:10px}}
@media(max-width:870px){.metrics{grid-template-columns:repeat(2,minmax(0,1fr))}.metrics a:nth-child(3)::before{display:none}.voyage{padding:22px;gap:15px}.identity{width:48%}}
@media(max-width:660px){.voyage::before{display:none}.identity{flex:1;min-width:0}.portrait{width:58px;height:58px;font-size:24px}.name-row,.space{gap:5px}.space span{padding:0;border:0}.name-row h2{font-size:19px}.metrics a{padding:9px 6px}.metrics a>.el-icon:first-child{width:34px;height:34px;font-size:19px}.value{font-size:21px}.arrow{display:none}}
</style>
