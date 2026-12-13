<template>
  <div class="history-item" :class="{ expense: item.change < 0 }">
    <el-icon><Present v-if="item.change < 0"/><CircleCheck v-else/></el-icon>
    <div>
      <div>{{ item.description || (item.change < 0 ? '积分兑换' : '获得积分') }}</div>
      <time :datetime="item.createdAt">{{ date }}</time>
    </div>
    <strong>{{ item.change > 0 ? '+' : '' }}{{ item.change }}</strong>
  </div>
</template>
<script setup lang="ts">
import { computed } from 'vue'
import { Present, CircleCheck } from '@element-plus/icons-vue'
import type { ScoreHistory } from '@/api/gamification'

const props = defineProps<{ item: ScoreHistory }>()
const date = computed(() => {
  const value = new Date(props.item.createdAt)
  return Number.isNaN(value.getTime()) ? '' : value.toLocaleString('zh-CN', {
    year:'numeric', month:'2-digit', day:'2-digit', hour:'2-digit', minute:'2-digit'
  })
})
</script>
<style scoped>
.history-item {display:grid;grid-template-columns:auto minmax(0,1fr) auto;align-items:center;gap:14px;padding:13px 0;overflow-wrap:anywhere}
.history-item+.history-item {border-top:1px solid var(--color-border)}
time {font-size:12px;color:var(--color-text-secondary)}
.el-icon {font-size:20px;width:38px;height:38px;border-radius:12px;color:#08846a;background:#dcf8f1}
.expense .el-icon {color:#7751c0;background:#eeeaff}
strong {font-size:17px;color:#09806a;font-variant-numeric:tabular-nums}
.dark-mode strong {color:#6cdfbe}
.expense strong {color:var(--color-text-primary)}
</style>
