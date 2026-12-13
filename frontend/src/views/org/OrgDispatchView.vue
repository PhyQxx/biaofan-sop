<template>
  <div class="dispatch-page">
    <div class="page-header">
      <h2 class="page-title">派发管理</h2>
      <p class="page-desc">把组织内已发布的 SOP 指派给成员执行，可设置截止时间</p>
    </div>

    <div v-if="!currentOrgId" class="card empty-card">
      <span class="empty-icon">🏢</span>
      <h3>请先切换到组织空间</h3>
      <p>派发是组织功能，需要先在顶部切换到组织空间</p>
    </div>

    <template v-else>
      <!-- 发起派发 -->
      <div class="card form-card">
        <h3 class="section-title">发起派发</h3>

        <div class="form-group">
          <label>选择 SOP（仅已发布）</label>
          <div v-if="loadingSops" class="loading-hint">加载中...</div>
          <div v-else-if="!publishedSops.length" class="loading-hint">
            该组织暂无已发布的 SOP，请先创建并发布
          </div>
          <select v-else v-model="form.sopId" class="form-select">
            <option v-for="sop in publishedSops" :key="sop.id" :value="sop.id">
              {{ sop.title }}
            </option>
          </select>
        </div>

        <div class="form-group">
          <label>执行人（可多选，已选 {{ form.assigneeIds.length }} 人）</label>
          <div v-if="loadingMembers" class="loading-hint">加载中...</div>
          <div v-else-if="!assignableMembers.length" class="loading-hint">组织内暂无其他成员</div>
          <div v-else>
            <el-input v-model="memberQuery" clearable placeholder="搜索执行人" />
            <div class="member-grid">
            <label
              v-for="m in assignableMembers.filter(person => person.username.includes(memberQuery.trim()))"
              :key="m.userId"
              class="member-check"
              :class="{ checked: form.assigneeIds.includes(m.userId) }"
            >
              <input
                type="checkbox"
                :value="m.userId"
                v-model="form.assigneeIds"
              />
              <span class="member-avatar">{{ m.username.charAt(0) }}</span>
              <span class="member-name">{{ m.username }}</span>
              <span class="member-role">{{ roleLabel(m.role) }}</span>
            </label>
          </div>
          </div>
        </div>

        <div class="form-group">
          <label>截止时间（可选）</label>
          <input v-model="form.deadline" type="datetime-local" class="form-select" />
        </div>

        <div class="form-actions">
          <button
            class="btn-primary"
            :disabled="submitting || !form.sopId || !form.assigneeIds.length"
            @click="handleDispatch"
          >
            {{ submitting ? '派发中...' : `派发给 ${form.assigneeIds.length} 人` }}
          </button>
          <span class="form-hint">已有同一 SOP 未完成任务的成员会被跳过</span>
        </div>
      </div>

      <!-- 我发起的派发 -->
      <div class="card list-card">
        <h3 class="section-title">我发起的派发</h3>
        <div v-if="loadingDispatches" class="loading-hint">加载中...</div>
        <div v-else-if="!dispatches.length" class="empty-hint">还没有派发记录</div>
        <table v-else class="data-table">
          <thead>
            <tr>
              <th>SOP</th>
              <th>执行人</th>
              <th>状态</th>
              <th>截止时间</th>
              <th>派发时间</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="d in dispatches" :key="d.id">
              <td class="sop-cell">{{ d.sopTitle || `SOP #${d.sopId}` }}</td>
              <td>{{ d.assigneeName || d.assigneeId }}</td>
              <td>
                <span class="status-tag" :class="statusClass(d.executionStatus)">
                  {{ statusLabel(d.executionStatus) }}
                </span>
              </td>
              <td>{{ formatDate(d.deadline) }}</td>
              <td>{{ formatDate(d.dispatchedAt) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端派发管理页
 * - 发起派发：选择组织内已发布的 SOP、组织成员，可设置截止时间
 * - 我发起的派发：状态以对应执行单为准
 */
import { ref, computed, onMounted, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useSopStore } from '@/stores/sop'
import { getOrgMembers, type OrgMember } from '@/api/org'
import { getMyDispatches, batchDispatch, type DispatchView } from '@/api/dispatch'

const authStore = useAuthStore()
const sopStore = useSopStore()

const currentOrgId = computed(() => authStore.currentOrgId)
const myUserId = computed(() => authStore.userInfo?.id)

const loadingSops = ref(false)
const loadingMembers = ref(false)
const loadingDispatches = ref(false)
const submitting = ref(false)

const publishedSops = ref<{ id: number; title: string }[]>([])
const members = ref<OrgMember[]>([])
const dispatches = ref<DispatchView[]>([])

const form = ref({
  sopId: null as number | null,
  assigneeIds: [] as number[],
  deadline: '',
})

// 排除自己：给自己派发没有意义
const memberQuery = ref('')
const assignableMembers = computed(() =>
  members.value.filter(m => m.userId !== myUserId.value))

const STATUS_LABELS: Record<string, string> = {
  pending: '待开始', in_progress: '进行中', completed: '已完成',
  overdue: '已逾期', abnormal: '异常处理中', cancelled: '已终止',
}
const statusLabel = (s?: string | null) => (s ? STATUS_LABELS[s] || s : '已失效')
const statusClass = (s?: string | null) => {
  const map: Record<string, string> = {
    pending: 'tag-gray', in_progress: 'tag-blue', completed: 'tag-green',
    overdue: 'tag-red', abnormal: 'tag-red', cancelled: 'tag-gray',
  }
  return s ? map[s] || 'tag-gray' : 'tag-gray'
}
const roleLabel = (r: string) => ({ owner: '所有者', admin: '管理员', member: '成员' }[r] || r)

const formatDate = (d?: string | null) => {
  if (!d) return '-'
  return d.replace('T', ' ').substring(0, 16)
}

async function loadSops() {
  if (!currentOrgId.value) return
  loadingSops.value = true
  try {
    const res: any = await sopStore.fetchMySops(1, 100, currentOrgId.value)
    if (res.code === 200) {
      publishedSops.value = (res.data.records || [])
        .filter((s: any) => s.status === 'published')
        .map((s: any) => ({ id: s.id, title: s.title }))
      // 默认选中第一个
      if (publishedSops.value.length && !form.value.sopId) {
        form.value.sopId = publishedSops.value[0].id
      }
    }
  } finally {
    loadingSops.value = false
  }
}

async function loadMembers() {
  if (!currentOrgId.value) return
  loadingMembers.value = true
  try {
    const res = await getOrgMembers(currentOrgId.value)
    if (res.code === 200) members.value = res.data
  } finally {
    loadingMembers.value = false
  }
}

async function loadDispatches() {
  loadingDispatches.value = true
  try {
    const res = await getMyDispatches()
    if (res.code === 200) dispatches.value = res.data
  } finally {
    loadingDispatches.value = false
  }
}

async function handleDispatch() {
  if (!form.value.sopId || !form.value.assigneeIds.length) return
  submitting.value = true
  try {
    const res = await batchDispatch({
      templateIds: [form.value.sopId],
      assigneeIds: form.value.assigneeIds,
      deadline: form.value.deadline || undefined,
    })
    if (res.code !== 200) {
      ElMessage.error(res.message || '派发失败')
      return
    }
    const created = res.data?.created ?? 0
    ElMessage.success(created > 0 ? `已派发给 ${created} 人` : '没有需要派发的成员（都已有未完成的同一任务）')
    // 重置执行人与截止时间，便于继续派发下一个 SOP
    form.value.assigneeIds = []
    form.value.deadline = ''
    await loadDispatches()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '派发失败')
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  loadDispatches()
})

// 切换组织空间后重新加载
watch(currentOrgId, () => {
  form.value.sopId = null
  form.value.assigneeIds = []
  loadSops()
  loadMembers()
})
</script>

<style scoped>
.dispatch-page { max-width: 920px; margin: 0 auto; }
.page-header { margin-bottom: 24px; }
.page-title { margin: 0 0 6px; font-size: 26px; font-weight: 700; }
.page-desc { margin: 0; font-size: 14px; color: var(--color-text-secondary); }

.card { background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 20px 24px; margin-bottom: 16px; }
.empty-card { text-align: center; padding: 48px; }
.empty-icon { font-size: 44px; display: block; margin-bottom: 8px; }
.empty-card h3 { margin: 0 0 4px; }
.empty-card p { margin: 0; color: var(--color-text-secondary); font-size: 14px; }

.section-title { margin: 0 0 14px; font-size: 16px; font-weight: 700; }
.form-group { margin-bottom: 16px; }
.form-group label { display: block; font-size: 13px; font-weight: 600; color: var(--color-text-secondary); margin-bottom: 6px; }
.form-select { width: 100%; max-width: 420px; height: 36px; padding: 0 10px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); font-size: 14px; background: #fff; }

.member-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 8px; }
.member-check {
  display: flex; align-items: center; gap: 8px; padding: 8px 10px;
  border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md);
  cursor: pointer; transition: var(--transition-fast); background: #fff;
}
.member-check.checked { border-color: var(--color-primary); background: var(--color-primary-subtle, #F0F3FF); }
.member-check input { accent-color: var(--color-primary); }
.member-avatar { width: 26px; height: 26px; border-radius: 50%; background: linear-gradient(135deg, #667eea, #764ba2); color: #fff; font-size: 12px; display: flex; align-items: center; justify-content: center; flex-shrink: 0; }
.member-name { font-size: 13px; font-weight: 600; flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.member-role { font-size: 11px; color: var(--color-text-muted, #999); }

.form-actions { display: flex; align-items: center; gap: 12px; margin-top: 4px; }
.btn-primary { height: 38px; padding: 0 22px; background: var(--color-primary); color: #fff; border: none; border-radius: var(--radius-md); font-size: 14px; font-weight: 600; cursor: pointer; }
.btn-primary:disabled { opacity: 0.5; cursor: default; }
.form-hint { font-size: 12px; color: var(--color-text-muted, #999); }

.loading-hint, .empty-hint { padding: 16px 0; font-size: 13px; color: var(--color-text-muted, #999); }

.data-table { width: 100%; border-collapse: collapse; font-size: 13px; }
.data-table th { text-align: left; padding: 8px 10px; color: var(--color-text-muted, #999); font-weight: 600; border-bottom: 1px solid var(--color-border-light); }
.data-table td { padding: 10px; border-bottom: 1px solid var(--color-border-light); }
.sop-cell { font-weight: 600; }

.status-tag { padding: 2px 10px; border-radius: 12px; font-size: 12px; white-space: nowrap; }
.tag-blue { background: #E8F3FF; color: #1890FF; }
.tag-green { background: #E9F9EE; color: var(--color-success); }
.tag-red { background: #FFF1F0; color: var(--color-error); }
.tag-gray { background: #F0F1F5; color: var(--color-text-secondary); }
</style>
