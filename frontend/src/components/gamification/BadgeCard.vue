<template>
  <button type="button"
    class="badge-card"
    :class="{
      'badge-unlocked': badge.unlocked,
      'badge-locked': !badge.unlocked,
      [`rarity-${badge.rarity}`]: badge.unlocked,
    }"
    @click="$emit('click')"
  >
    <div class="badge-icon-wrap">
      <span v-if="badge.icon" class="badge-icon">{{ badge.icon }}</span>
      <el-icon v-else class="badge-icon"><Medal /></el-icon>
    </div>
    <div class="badge-name">{{ badge.name }}</div>
    <div class="badge-date" v-if="badge.unlocked">已解锁</div>
    <div class="badge-date" v-else-if="badge.progress !== undefined">
      {{ badge.progress }}/{{ badge.target }}
    </div>
    <div v-else class="badge-date">未解锁</div>
    <div class="badge-progress-bar" v-if="!badge.unlocked && badge.progress !== undefined">
      <div
        class="badge-progress-fill"
        :style="{ width: `${((badge.progress || 0) / (badge.target || 1)) * 100}%` }"
      ></div>
    </div>
    <div class="badge-rarity-line" :class="`rarity-line-${badge.rarity}`"></div>
  </button>
</template>

<script setup lang="ts">


/**
 * 徽章卡片组件
 * - 展示单个徽章（图标、名称、描述、是否已获得）
 * - 已获得 vs 未获得（灰色）样式区分
 */
import { Medal } from '@element-plus/icons-vue'
import type { Badge } from '@/api/gamification'

defineProps<{ badge: Badge }>()
defineEmits<{ click: [] }>()

</script>

<style scoped>
.badge-card {
  width: 100%;
  height: 160px;
  background: var(--color-bg-elevated);
  border-radius: var(--radius-lg);
  padding: 14px 10px 12px;
  display: flex;
  flex-direction: column;
  align-items: center;
  cursor: pointer;
  position: relative;
  overflow: hidden;
  transition: transform var(--transition-normal), box-shadow var(--transition-normal);
  border: 2px solid transparent;
}
.badge-card:hover {
  transform: translateY(-4px);
}
.badge-unlocked.rarity-bronze {
  border-color: var(--color-bronze);
}
.badge-unlocked.rarity-silver {
  border-color: var(--color-silver);
  box-shadow: 0 0 12px rgba(192, 192, 192, 0.3);
}
.badge-unlocked.rarity-gold {
  border-color: var(--color-gold);
  box-shadow: 0 0 16px rgba(255, 215, 0, 0.4);
}
.badge-unlocked:hover {
  box-shadow: 0 8px 24px rgba(91, 127, 255, 0.3);
}
.badge-locked {
  border: 1px solid var(--color-border);
  background: var(--color-bg-base);
}
.badge-locked:hover {
  opacity: 0.9;
}
.badge-icon-wrap {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: var(--space-sm);
}
.badge-unlocked.rarity-bronze .badge-icon-wrap { background: rgba(205, 127, 50, 0.15); }
.badge-unlocked.rarity-silver .badge-icon-wrap { background: rgba(192, 192, 192, 0.15); }
.badge-unlocked.rarity-gold .badge-icon-wrap { background: var(--color-gold-subtle); }
.badge-locked .badge-icon-wrap { background: var(--color-primary-light);color:var(--color-primary);filter:grayscale(.65); }
.badge-icon {
  font-size: 28px;
  line-height: 1;
}
.badge-name {
  font-size: var(--font-size-sm);
  color: var(--color-text-primary);
  text-align: center;
  font-weight: 600;
  line-height: 1.3;
  margin-bottom: 4px;
}
.badge-locked .badge-name {
  color: var(--color-text-secondary);
}
.badge-date {
  font-size: var(--font-size-xs);
  color: var(--color-text-secondary);
  margin-bottom: 4px;
}
.badge-progress-bar {
  width: 80%;
  height: 4px;
  background: var(--color-border);
  border-radius: 2px;
  margin-bottom: 4px;
  overflow: hidden;
}
.badge-progress-fill {
  height: 100%;
  background: var(--color-primary);
  border-radius: 2px;
  transition: width 0.3s ease;
}
.badge-rarity-line {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 3px;
}
.rarity-line-bronze { background: var(--color-bronze); }
.rarity-line-silver { background: linear-gradient(90deg, var(--color-silver), #e8e8e8); }
.rarity-line-gold { background: linear-gradient(90deg, #ffa500, var(--color-gold)); }
</style>
