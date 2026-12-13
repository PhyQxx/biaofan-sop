<template>
  <el-dialog v-model="visible" title="发起执行" width="min(520px, 94vw)" append-to-body>
    <form @submit.prevent="search(1)">
      <el-input v-model="keyword" placeholder="搜索已发布的 SOP" clearable @clear="search(1)" />
      <el-button native-type="submit" :loading="loading">搜索</el-button>
    </form>
    <div v-loading="loading" class="options">
      <div v-for="sop in results" :key="sop.id" class="option">
        <b>{{ sop.title }}</b>
        <el-button round type="primary" :disabled="busy" @click="start(sop.id)">
          {{ existing(sop.id) ? '进入已有任务' : '开始执行' }}
        </el-button>
      </div>
      <el-empty v-if="!loading && !results.length" :description="error || '没有匹配的已发布流程'" :image-size="72" />
    </div>
    <el-pagination v-if="total > 8" layout="prev,pager,next" :page-size="8" :total="total" :current-page="page" @current-change="search"/>
    <template #footer><el-button link @click="router.push('/sop/new')">新建 SOP</el-button></template>
  </el-dialog>
</template>
<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import request from '@/api'
import type { ApiResponse, Sop } from '@/types'
import type { useTasks } from '@/composables/useTasks'

const props = defineProps<{ tasks: ReturnType<typeof useTasks>['tasks']['value'] }>()
const router = useRouter()
const auth = useAuthStore()
const visible = ref(false)
const keyword = ref('')
const results = ref<Sop[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const busy = ref(false)
const error = ref('')
let serial = 0

function existing(id: number) {
  return props.tasks.find(t => t.sopId === id && ['pending', 'in_progress'].includes(t.status))
}
async function search(next: number) {
  const id = ++serial
  loading.value = true
  error.value = ''
  results.value = []
  total.value = 0
  page.value = next
  try {
    const res = await request.get<unknown, ApiResponse<{records:Sop[], total:number}>>('/sop/my', {
      params: { orgId: auth.currentOrgId, page: next, size: 8, keyword: keyword.value.trim(), status: 'published' },
    })
    if (id !== serial) return
    if (res.code !== 200) throw new Error()
    results.value = res.data.records
    total.value = res.data.total
  } catch {
    if (id === serial) error.value = '读取失败，请重新搜索'
  } finally {
    if (id === serial) loading.value = false
  }
}
async function start(id: number) {
  if (busy.value) return
  busy.value = true
  try {
    const task = existing(id)
    if (task) await router.push('/' + task.kind + '/' + task.id)
    else {
      const response = await request.post<unknown, ApiResponse<{id:number}>>('/execution/start/' + id)
      if (response.code !== 200 || !response.data?.id) return ElMessage.error(response.message || '发起执行失败')
      await router.push('/execution/' + response.data.id)
    }
    visible.value = false
  } catch {
    ElMessage.error('发起执行失败，请稍后再试')
  } finally {
    busy.value = false
  }
}
defineExpose({ open() { keyword.value = ''; visible.value = true; search(1) } })
</script>
<style scoped>
form,.option {display:flex;align-items:center;gap:10px;justify-content:space-between}
.options {min-height:100px;max-height:49vh;overflow:auto}
.option {padding:14px 0;border-bottom:1px solid var(--color-border);overflow-wrap:anywhere}
</style>
