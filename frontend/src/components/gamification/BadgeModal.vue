<template>
  <el-dialog append-to-body :model-value="true" width="min(400px,92vw)" title="徽章详情" align-center @closed="$emit('close')">
    <article class="badge-modal">
      <div class="emblem">
        <span v-if="badge.icon">{{ badge.icon }}</span>
        <el-icon v-else><Medal /></el-icon>
      </div>
      <h2>{{ badge.name }}</h2>
      <p>{{ rarityText[badge.rarity] }} · {{ badge.unlocked ? '已解锁' : '尚未解锁' }}</p>
      <section>
        <strong>获得条件</strong>
        <p>{{ badge.condition || badge.description || '暂未设置条件说明' }}</p>
        <p v-if="badge.condition && badge.condition !== badge.description">{{ badge.description }}</p>
        <p v-if="badge.rewardExp || badge.rewardScore">
          <span v-if="badge.rewardExp">+{{ badge.rewardExp }} EXP　</span>
          <span v-if="badge.rewardScore">+{{ badge.rewardScore }} 积分</span>
        </p>
        <template v-if="!badge.unlocked && badge.progress !== undefined && badge.target">
          <p>当前进度 {{ badge.progress }} / {{ badge.target }}</p>
          <el-progress :percentage="Math.min(100, 100 * badge.progress / badge.target)" :show-text="false" />
        </template>
      </section>
    </article>
  </el-dialog>
</template>
<script setup lang="ts">
import { Medal } from '@element-plus/icons-vue'
import type { Badge } from '@/api/gamification'
defineProps<{ badge: Badge }>()
defineEmits<{ close: [] }>()
const rarityText = { bronze: '铜牌', silver: '银牌', gold: '金牌' }
</script>
<style scoped>
.badge-modal {padding:6px;text-align:center;color:var(--color-text-primary);overflow-wrap:anywhere}
.emblem {width:76px;height:76px;margin:0 auto 12px;display:grid;place-items:center;border-radius:50%;font-size:38px;color:var(--color-primary);background:var(--color-primary-light)}
h2 {font-size:20px}
p {color:var(--color-text-secondary);margin-top:6px;line-height:1.6}
section {margin-top:22px;text-align:left;padding:16px;border-radius:14px;background:var(--color-bg-base)}
</style>
