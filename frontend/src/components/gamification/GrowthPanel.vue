<template>
  <section class="card quests" :class="{ compact }">
    <header>
      <h2>{{ compact ? '今日成长' : '赛季挑战' }}</h2>
      <router-link v-if="compact" to="/profile?tab=growth">赛季挑战 ›</router-link>
      <router-link v-else to="/leaderboard">积分排行 <el-icon><ArrowRight /></el-icon></router-link>
    </header>
    <el-skeleton v-if="loading" animated :rows="3"/>
    <template v-else>
      <template v-if="compact && stats">
        <div class="line"><strong>Lv. {{ stats.level }} · {{ stats.rankName }}</strong><span>{{ stats.totalScore }} 累计积分</span></div>
        <el-progress :percentage="Math.min(100, stats.expProgress || 0)" :show-text="false" />
      </template>
      <template v-if="season && compact">
        <div class="line"><strong>{{ season.completed ? '今日已签到' : '完成一次流程签到' }}</strong><span>连续 {{ stats?.streakDays ?? '—' }} 天</span></div>
        <div class="line"><span>每日挑战 · 完成 3 次流程</span><b>{{ season.completed >= 3 ? '已达成' : season.completed + ' / 3' }}</b></div>
        <div class="line"><span>{{ season.month }} 赛季 · {{ season.title }}</span><strong>{{ season.earned }} 分</strong></div>
      </template>
      <template v-else-if="season">
        <div class="daily">
          <el-progress type="circle" :percentage="Math.min(100, season.completed * 100 / 3)" :width="72" :stroke-width="6" :color="season.completed >= 3 ? '#10ad8b' : '#0878f9'">
            <strong>{{ Math.min(season.completed, 3) }} / 3</strong>
          </el-progress>
          <div class="description">
            <h3>每日挑战</h3>
            <p>{{ season.completed >= 3 ? '今日挑战已完成' : season.completed ? '再完成 ' + (3 - season.completed) + ' 个流程即可达成' : '完成首个流程自动签到' }}</p>
          </div>
          <router-link v-if="!season.completed" to="/execution">去完成 <el-icon><ArrowRight /></el-icon></router-link>
          <span v-else class="checked"><el-icon><CircleCheck /></el-icon> 已签到</span>
        </div>
        <div class="line">
          <h3>{{ Number(season.month.slice(-2)) }} 月赛季 · {{ season.title }}</h3>
          <strong>{{ season.earned }} 积分</strong>
        </div>
        <div class="tiers">
          <div v-for="tier in tiers" :key="tier.points" :class="{ earned: season.earned >= tier.points }">
            <div class="bar"></div>
            <b>{{ tier.name }}</b>
            <span>{{ tier.points }} 分</span>
          </div>
        </div>
        <details>
          <summary>赛季规则 · {{ season.endsOn }} 结束</summary>
          <p>每天完成 3 个流程可达成挑战。赛季按当月获得的积分解锁称号，兑换商品不影响成绩。</p>
        </details>
        <details v-if="season.teams.length" :open="showTeams">
          <summary>团队竞赛 · 本月新增积分</summary>
          <div v-for="(team,index) in season.teams" :key="team.orgId" class="line">
            <span>{{ index + 1 }}　{{ team.orgName }}</span><b>{{ team.score }} 分</b>
          </div>
        </details>
      </template>
      <button v-if="!season || (compact && !stats)" type="button" @click="load">成长数据未加载，点击重试</button>
    </template>
  </section>
</template>
<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ArrowRight, CircleCheck } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { gamificationApi, type GamificationProfile } from '@/api/gamification'
import request from '@/api'
import type { ApiResponse } from '@/types'

const props = defineProps<{ compact?: boolean, showTeams?: boolean }>()
interface Season {
  month: string
  title: string
  completed: number
  endsOn: string
  earned: number
  teams: { orgId: number, orgName: string, score: number }[]
}
const tiers = [{ name: '启航者', points: 1 }, { name: '远航者', points: 100 }, { name: '领航者', points: 300 }]
const orgId = useAuthStore().currentOrgId
const stats = ref<GamificationProfile | null>(null)
const season = ref<Season>()
const loading = ref(true)
async function load() {
  loading.value = true
  const [profile, current] = await Promise.all([
    props.compact ? gamificationApi.getProfile(orgId).catch(() => null) : null,
    request.get<unknown, ApiResponse<Season>>('/gamification/season', { params: { orgId } }).catch(() => null)
  ])
  stats.value = profile
  season.value = current?.code === 200 ? current.data : undefined
  loading.value = false
}
onMounted(load)
</script>
<style scoped>
.quests {padding:24px 26px;text-align:left}
.compact {margin-top:20px;padding:22px 24px}
header,.line,.daily,a,.checked {display:flex;align-items:center;gap:6px}
header,.line {justify-content:space-between;flex-wrap:wrap;gap:10px}
header {margin-bottom:18px}
h2 {font-size:18px}
h3 {font-size:15px}
a,b,button {color:var(--color-primary)}
button {background:none;border:0;font-size:14px;padding:14px 0}
.line {margin:18px 0 10px}
.compact .line {margin:14px 0 0;color:var(--color-text-secondary);font-size:13px}
.compact .line:first-of-type {margin-bottom:8px}
strong {color:var(--color-text-primary)}
.daily {padding:14px 18px;background:var(--color-primary-subtle);border-radius:16px;gap:16px}
.daily strong {font-size:15px}
.description {flex:1}
p,summary {font-size:13px;color:var(--color-text-secondary);line-height:1.6}
p {margin-top:5px}
.checked {color:var(--color-primary);font-size:13px}
.tiers {display:grid;grid-template-columns:repeat(3,1fr);gap:6px}
.tiers>div {text-align:center;font-size:13px}
.tiers span,.tiers b {display:block;color:var(--color-text-secondary)}
.tiers .earned b {color:var(--color-primary)}
.bar {height:6px;border-radius:6px;background:var(--color-border);margin:4px 0 8px}
.earned .bar {background:linear-gradient(90deg,#58bcff,#0878f9)}
details {margin-top:15px;border-top:1px solid var(--color-border);padding-top:12px}
summary {cursor:pointer}
summary:hover {color:var(--color-primary)}
@media(max-width:600px){.quests{padding:20px}.daily{gap:10px;padding:12px;flex-wrap:wrap}.description{min-width:120px}}
</style>
