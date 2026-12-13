<template>
  <article class="top3-card" :class="'rank-' + item.rank">
    <div class="medal">第 {{ item.rank }} 名</div>
    <span v-if="item.isMe" class="me">我</span>
    <h2>{{ item.username }}</h2>
    <div class="points"><strong>{{ item.score }}</strong> 积分</div>
    <span>Lv.{{ item.level }} · {{ item.rankTitle }}</span>
  </article>
</template>

<script setup lang="ts">
import type { LeaderboardItem } from '@/api/gamification'
defineProps<{ item: LeaderboardItem }>()
</script>

<style scoped>
.top3-card {
  position: relative;
  border-radius: var(--radius-lg);
  padding: 24px;
  background: radial-gradient(circle at top right, var(--tint), transparent 65%), var(--paper);
  border: 1px solid var(--rim);
  color: var(--color-text-secondary);
  box-shadow: var(--shadow-sm);
}
.rank-1 { --tint: #ffc3384a; --ink:#805000; --badge:#ffedbb }
.rank-2 { --tint: #9eb8e14a; --ink:#384e72; --badge:#e1ebfc }
.rank-3 { --tint: #ed93634a; --ink:#943d14; --badge:#ffe3d1 }
.medal {display:inline-block; color:var(--ink); background:var(--badge); font-weight:600; padding:6px 12px; border-radius:20px}
.me {position:absolute;right:24px;top:28px;color:var(--color-text-primary)}
h2 {margin:20px 0 6px;overflow-wrap:anywhere;font-size:20px;color:var(--color-text-primary)}
.points {margin-bottom:12px}
strong {font-size:32px;color:var(--color-primary);font-variant-numeric:tabular-nums}
</style>
