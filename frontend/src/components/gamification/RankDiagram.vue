<template>
  <div class="rank-diagram">
    <div class="diagram-title">段位进程</div>
    <div class="rank-track">
      <div
        v-for="(r, i) in ranks"
        :key="r.id"
        class="rank-node"
        :class="{
          'rank-active': rankIndex >= i,
          'rank-current': currentRank === r.id,
          'rank-locked': rankIndex < i,
        }"
      >
        <div class="rank-circle">
          <span class="rank-node-emoji">{{ r.emoji }}</span>
          <div class="rank-glow" v-if="currentRank === r.id"></div>
        </div>
        <div class="rank-node-name">{{ r.name }}</div>
        <div class="rank-node-exp" v-if="currentRank === r.id">当前段位</div>
      </div>
      <div class="rank-line">
        <div class="rank-line-fill" :style="{ width: lineProgress }"></div>
      </div>
    </div>
    <div class="rank-tip" v-if="nextRank">
      <span>下一段位 · {{ nextRank.name }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">


/**
 * 等级段位图表组件
 * - 用图形化方式展示等级体系
 * - 当前等级高亮
 */
import { computed } from 'vue'

const props = defineProps<{
  currentRank: string
}>()

const ranks = [
  { id: 'bronze', name: '青铜', emoji: '🥉' },
  { id: 'silver', name: '白银', emoji: '🥈' },
  { id: 'gold', name: '黄金', emoji: '🥇' },
  { id: 'diamond', name: '钻石', emoji: '💎' },
  { id: 'king', name: '王者', emoji: '👑' },
]

const rankIndex = computed(() => ranks.findIndex((r) => r.id === props.currentRank))
const nextRank = computed(() => ranks[rankIndex.value + 1] || null)

const lineProgress = computed(() => Math.max(0, rankIndex.value) * 100 / (ranks.length - 1) + '%')
</script>

<style scoped>
.rank-diagram { margin-top: var(--space-sm); }
.diagram-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-secondary);
  margin-bottom: var(--space-lg);
  text-transform: uppercase;
  letter-spacing: 0.5px;
}
.rank-track {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  position: relative;
  padding-bottom: 8px;
}
.rank-line {
  position: absolute;
  top: 20px;
  left: 10%;
  right: 10%;
  height: 4px;
  background: var(--color-border);
  border-radius: 2px;
  z-index: 0;
}
.rank-line-fill {
  height: 100%;
  background: var(--color-primary);
  border-radius: 2px;
  transition: width 0.8s ease-out;
}
.rank-node {
  display: flex;
  flex-direction: column;
  align-items: center;
  z-index: 1;
  flex: 1;
}
.rank-circle {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  position: relative;
  margin-bottom: 6px;
  background: var(--color-border);
  border: 3px solid var(--color-border);
  transition: all 0.3s;
}
.rank-locked .rank-circle { background: var(--color-bg-base); }
.rank-locked .rank-node-emoji { opacity:.5 }
.rank-active .rank-circle { background: var(--color-primary-light); border-color: var(--color-primary); }
.rank-current .rank-circle {
  border-color: var(--color-gold);
  box-shadow: 0 0 16px rgba(255, 215, 0, 0.5);
  animation: current-pulse 1.5s ease-in-out infinite;
}
@keyframes current-pulse {
  0%, 100% { box-shadow: 0 0 16px rgba(255, 215, 0, 0.5); }
  50% { box-shadow: 0 0 24px rgba(255, 215, 0, 0.8); }
}
.rank-node-emoji { line-height: 1; }
.rank-glow {
  position: absolute;
  inset: -4px;
  border-radius: 50%;
  border: 2px solid rgba(255, 215, 0, 0.3);
  animation: glow-ring 2s ease-in-out infinite;
}
@keyframes glow-ring {
  0%, 100% { transform: scale(1); opacity: 0.5; }
  50% { transform: scale(1.15); opacity: 0; }
}
.rank-node-name {
  font-size: var(--font-size-sm);
  font-weight: 600;
  color: var(--color-text-secondary);
  margin-bottom: 2px;
}
.rank-active .rank-node-name { color: var(--color-text-primary); }
.rank-node-exp { font-size: 10px; color: var(--color-text-muted); }
.rank-active .rank-node-exp { color: var(--color-text-secondary); }
.rank-tip {
  text-align: center;
  font-size: var(--font-size-sm);
  color: var(--color-primary);
  margin-top: 14px;
  font-weight: 600;
}
</style>
