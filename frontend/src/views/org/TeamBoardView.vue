<template>
  <div class="team-board-page">
    <div class="page-header">
      <h2 class="page-title">👥 团队看板</h2>
      <p class="page-desc">组织成员的执行概况与逾期任务（4.1）</p>
    </div>

    <div v-if="!currentOrgId" class="card empty-card">
      <span class="empty-icon">🏢</span>
      <h3>请先切换到组织空间</h3>
      <p>团队看板是组织功能，需要先在顶部切换到组织空间</p>
    </div>

    <template v-else>
      <!-- 成员执行概况 -->
      <div class="card">
        <h3 class="section-title">成员执行概况</h3>
        <div v-if="loading" class="loading-hint">加载中...</div>
        <div v-else-if="!members.length" class="empty-hint">该组织还没有执行记录</div>
        <table v-else class="data-table">
          <thead>
            <tr>
              <th>成员</th>
              <th>角色</th>
              <th>总数</th>
              <th>已完成</th>
              <th>进行中</th>
              <th>逾期</th>
              <th>完成率</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="m in members" :key="m.userId">
              <td class="name-cell">{{ m.username }}</td>
              <td><span class="role-tag" :class="m.role">{{ roleLabel(m.role) }}</span></td>
              <td>{{ m.totalCount }}</td>
              <td class="ok">{{ m.completedCount }}</td>
              <td>{{ m.inProgressCount }}</td>
              <td :class="{ 'bad': m.overdueCount > 0 }">{{ m.overdueCount }}</td>
              <td>{{ m.completionRate }}%</td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 逾期任务 -->
      <div class="card">
        <h3 class="section-title">逾期任务（{{ overdue.length }}）</h3>
        <div v-if="!loading && !overdue.length" class="empty-hint">🎉 没有逾期任务</div>
        <div v-else class="overdue-list">
          <div v-for="task in overdue" :key="task.executionId" class="overdue-item">
            <div class="overdue-info">
              <span class="overdue-title">{{ task.sopTitle }}</span>
              <span class="overdue-executor">{{ task.executorName }}</span>
            </div>
            <button class="btn-xs" @click="router.push(`/execution/${task.executionId}`)">查看执行</button>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端团队看板（4.1）
 * - 组织成员的执行概况（总数 / 完成 / 进行中 / 逾期 / 完成率）
 * - 逾期任务列表
 */
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import request from '@/api'
import { useAuthStore } from '@/stores/auth'

interface TeamMemberStat {
  userId: number
  username: string
  role?: string | null
  totalCount: number
  completedCount: number
  inProgressCount: number
  overdueCount: number
  completionRate: number
}
interface OverdueTask {
  executionId: number
  sopTitle: string
  executorName: string
}

const router = useRouter()
const authStore = useAuthStore()

const currentOrgId = computed(() => authStore.currentOrgId)
const loading = ref(false)
const members = ref<TeamMemberStat[]>([])
const overdue = ref<OverdueTask[]>([])

const roleLabel = (r?: string | null) =>
  ({ owner: '所有者', admin: '管理员', member: '成员' }[r || ''] || '-')

async function loadBoard() {
  if (!currentOrgId.value) return
  loading.value = true
  try {
    const res: any = await request.get('/stats/team', { params: { orgId: currentOrgId.value } })
    if (res.code === 200) {
      members.value = res.data.members || []
      overdue.value = res.data.overdue || []
    } else {
      ElMessage.error(res.message || '加载团队看板失败')
    }
  } catch {
    ElMessage.error('加载团队看板失败')
  } finally {
    loading.value = false
  }
}

onMounted(loadBoard)

// 切换组织空间后重新加载
watch(currentOrgId, loadBoard)
</script>

<style scoped>
.team-board-page { max-width: 920px; margin: 0 auto; }
.page-header { margin-bottom: 20px; }
.page-title { margin: 0 0 6px; font-size: 26px; font-weight: 700; }
.page-desc { margin: 0; font-size: 14px; color: var(--color-text-secondary); }

.card { background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 20px 24px; margin-bottom: 16px; }
.empty-card { text-align: center; padding: 48px; }
.empty-icon { font-size: 44px; display: block; margin-bottom: 8px; }
.empty-card h3 { margin: 0 0 4px; }
.empty-card p { margin: 0; color: var(--color-text-secondary); font-size: 14px; }
.section-title { margin: 0 0 14px; font-size: 16px; font-weight: 700; }

.loading-hint, .empty-hint { padding: 16px 0; font-size: 13px; color: var(--color-text-muted, #999); }

.data-table { width: 100%; border-collapse: collapse; font-size: 13px; }
.data-table th { text-align: left; padding: 8px 10px; color: var(--color-text-muted, #999); font-weight: 600; border-bottom: 1px solid var(--color-border-light); }
.data-table td { padding: 10px; border-bottom: 1px solid var(--color-border-light); }
.name-cell { font-weight: 600; }
.ok { color: var(--color-success); }
.bad { color: var(--color-error); font-weight: 600; }
.role-tag { padding: 2px 10px; border-radius: 12px; font-size: 12px; background: #EEF1F6; }
.role-tag.owner { background: #FFF6E0; color: #D48806; }
.role-tag.admin { background: #E8F3FF; color: #1890FF; }

.overdue-list { display: flex; flex-direction: column; gap: 8px; }
.overdue-item {
  display: flex; justify-content: space-between; align-items: center;
  padding: 10px 14px; border-radius: var(--radius-md);
  background: #FFF8F7; border-left: 4px solid var(--color-error);
}
.overdue-title { font-size: 14px; font-weight: 600; color: var(--color-text-primary); margin-right: 12px; }
.overdue-executor { font-size: 13px; color: var(--color-text-secondary); }
.btn-xs { height: 28px; padding: 0 12px; border: 1px solid var(--color-border-light); border-radius: var(--radius-sm); background: #fff; font-size: 12px; cursor: pointer; }
</style>
