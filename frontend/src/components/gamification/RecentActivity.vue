<template>
  <section class="recent-activity card">
    <header>
      <h2>近期积分动态</h2>
      <router-link to="/profile?tab=history">全部明细 <el-icon><ArrowRight /></el-icon></router-link>
    </header>
    <div v-if="activities.length" class="ledger">
      <ScoreHistoryItem v-for="item in activities" :key="item.id" :item="item" />
    </div>
    <div v-else class="no-activity">
      <svg width="114" height="82" viewBox="0 0 114 82" fill="none" aria-hidden="true">
        <defs>
          <linearGradient id="receipt" x2=".6" y2="1"><stop stop-color="#ebf8ff"/><stop offset="1" stop-color="#9cc6ff"/></linearGradient>
          <linearGradient id="credit" x2="1" y2="1"><stop stop-color="#ffda78"/><stop offset="1" stop-color="#ff9d12"/></linearGradient>
        </defs>
        <ellipse cx="57" cy="73" rx="46" ry="6" fill="#6eabff" opacity=".14"/>
        <rect x="19" y="15" width="46" height="54" rx="8" fill="#81b5ff" transform="rotate(-13 42 42)"/>
        <g transform="rotate(8 56 38)">
          <rect x="32" y="6" width="48" height="62" rx="9" fill="url(#receipt)" stroke="#8bbbff"/>
          <rect x="37" y="11" width="38" height="52" rx="6" fill="white" opacity=".83"/>
          <path d="M45 24H66M45 33H66M45 42H57" stroke="#83b6ff" stroke-width="4" stroke-linecap="round"/>
        </g>
        <circle cx="79" cy="55" r="17" fill="url(#credit)" stroke="#fff2c6" stroke-width="3"/>
        <path d="m79 45 3 6 7 1-5 5 1 7-6-4-6 4 1-7-5-5 7-1Z" fill="#fffcdf"/>
        <path d="M95 9Q95 16 102 17 95 18 95 25 94 18 87 17 94 16 95 9" fill="#87bdff"/>
      </svg>
      <h3>还没有积分动态</h3>
      <p>完成 SOP 后，可在这里查看积分变化。</p>
      <router-link class="btn-primary" to="/execution">去执行台 <el-icon><Right /></el-icon></router-link>
    </div>
  </section>
</template>
<script setup lang="ts">
import { ArrowRight, Right } from '@element-plus/icons-vue'
import type { ScoreHistory } from '@/api/gamification'
import ScoreHistoryItem from './ScoreHistoryItem.vue'
defineProps<{ activities: ScoreHistory[] }>()
</script>
<style scoped>
.recent-activity {display:flex;flex-direction:column;padding:24px 26px}
header,header a {display:flex;align-items:center;justify-content:space-between;gap:5px}
h2 {font-size:18px}
header a {color:var(--color-primary);font-size:14px}
.ledger {margin-top:8px}
.no-activity {flex:1;padding:22px 0 8px;text-align:center;display:flex;flex-direction:column;align-items:center;justify-content:center}
h3 {font-size:16px;margin:12px 0 5px}
p {color:var(--color-text-secondary);margin-bottom:18px;font-size:14px}
@media(max-width:600px){.recent-activity{padding:20px}}
</style>
