<template>
  <article>
    <div class="product-icon"><span v-if="product.icon">{{ product.icon }}</span><el-icon v-else><Present /></el-icon></div>
    <h3>{{ product.name }}</h3>
    <p v-if="product.description">{{ product.description }}</p>
    <footer>
      <strong>{{ product.price }} 积分</strong>
      <span>{{ product.stock == null ? '不限量' : '库存 ' + product.stock }}</span>
    </footer>
    <button :disabled="busy || !!reason" @click="$emit('redeem', product)">{{ reason || '兑换' }}</button>
  </article>
</template>
<script setup lang="ts">
import { computed } from 'vue'
import { Present } from '@element-plus/icons-vue'
import type { StoreProduct } from '@/api/gamification'
const props = defineProps<{ product: StoreProduct, userScore: number | null, busy: boolean }>()
defineEmits<{ redeem: [product: StoreProduct] }>()
const reason = computed(() => {
  if (props.product.stock === 0) return '已售罄'
  if (props.userScore === null) return '余额暂不可用'
  if (props.userScore < props.product.price) return '还差 ' + (props.product.price - props.userScore) + ' 积分'
  return ''
})
</script>
<style scoped>
article {min-width:0;display:flex;flex-direction:column;padding:18px;gap:10px;border:1px solid var(--color-border);border-radius:18px;overflow-wrap:anywhere}
.product-icon {display:grid;place-items:center;height:84px;border-radius:12px;background:var(--color-primary-light);font-size:34px;color:var(--color-primary)}
h3 {font-size:16px}
footer {margin-top:auto;display:flex;align-items:center;justify-content:space-between;gap:6px;flex-wrap:wrap}
strong {font-size:16px;color:var(--color-primary)}
p,footer span {font-size:13px;color:var(--color-text-secondary)}
button {background:#0068df;border:0;color:white;border-radius:24px;padding:10px;font-size:14px}
button:hover:enabled {background:#005bc7}
button:disabled {background:var(--color-bg-base);color:var(--color-text-secondary);opacity:1}
</style>
