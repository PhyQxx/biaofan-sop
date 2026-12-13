<template>
  <div class="team-board-page">
    <div class="page-header">
      <div>
        <h1 class="page-title">团队看板</h1>
        <p class="page-desc">跟踪成员进度和逾期任务</p>
      </div>
      <router-link v-if="currentOrgId" class="btn-primary" to="/org/dispatch">派发任务</router-link>
    </div>

    <div v-if="!currentOrgId" class="card empty-card">
      <h3>请先切换到组织空间</h3>
      <p>团队看板属于组织协同功能，请在顶部切换至对应组织空间</p>
    </div>

    <template v-else>
      <div class="card table-card">
        <div class="card-head">
          <h3>成员任务进度</h3>
        </div>
        <div v-if="loading" class="loading-hint"><el-skeleton :rows="4" animated /></div>
        <div v-else-if="!members.length" class="empty-hint">该组织还没有执行记录</div>
        <table v-else class="data-table">
          <thead>
            <tr>
              <th>成员</th>
              <th>角色</th>
              <th>总任务</th>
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
              <td :class="{ bad: m.overdueCount > 0 }">{{ m.overdueCount }}</td>
              <td>
                <div class="rate-cell">
                  <div class="rate-bar">
                    <div class="rate-fill" :style="{ width: m.completionRate + '%' }" :class="{ warn: m.completionRate < 80 }"></div>
                  </div>
                  <span>{{ m.completionRate }}%</span>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="card section-card">
        <div class="card-head">
          <h3>逾期任务（{{ overdue.length }}）</h3>
        </div>
        <div v-if="!loading && !overdue.length" class="empty-hint">暂无逾期任务，团队执行健康</div>
        <div v-else class="overdue-list">
          <div v-for="task in overdue" :key="task.executionId" class="overdue-item">
            <div class="overdue-info">
              <span class="overdue-title">{{ task.sopTitle }}</span>
              <span class="overdue-executor">执行人：{{ task.executorName }}</span>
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
watch(currentOrgId, loadBoard)
</script>

<style scoped>
.team-board-page { display: flex; flex-direction: column; gap: 16px; }
.page-title { font-size: 22px; font-weight: 700; color: var(--color-text-primary); margin: 0 0 2px; }
.page-desc { font-size: 13px; color: var(--color-text-secondary); margin: 0; }

.table-card { overflow: hidden; }
.section-card { padding: 18px 20px; }
.card-head { padding: 16px 20px 12px; }
.section-card .card-head { padding: 0 0 12px; }
.card-head h3 { font-size: 15px; font-weight: 700; margin: 0; }

.empty-card { padding: 48px; text-align: center; }
.empty-card h3 { margin: 0 0 6px; font-size: 17px; }
.empty-card p { margin: 0; color: var(--color-text-secondary); font-size: 13.5px; }
.loading-hint, .empty-hint { padding: 20px; font-size: 13px; color: var(--color-text-muted); }

.data-table { width: 100%; border-collapse: collapse; font-size: 13.5px; }
.data-table th {
  text-align: left; padding: 10px 20px; font-size: 12px; font-weight: 600;
  color: var(--color-text-muted); background: var(--color-bg-surface); border-bottom: 1px solid var(--color-border);
}
.data-table td { padding: 12px 20px; border-bottom: 1px solid var(--color-border); }
.name-cell { font-weight: 600; }
.ok { color: var(--color-success); font-weight: 600; }
.bad { color: var(--color-error); font-weight: 600; }

.role-tag { padding: 2px 9px; border-radius: 99px; font-size: 11.5px; font-weight: 600; background: var(--color-bg-surface); color: var(--color-text-secondary); }
.role-tag.owner { background: var(--color-warning-subtle); color: var(--color-warning); }
.role-tag.admin { background: var(--color-primary-subtle); color: var(--color-primary); }

.rate-cell { display: flex; align-items: center; gap: 8px; font-weight: 600; }
.rate-bar { width: 72px; height: 6px; border-radius: 99px; background: var(--color-bg-surface); overflow: hidden; }
.rate-fill { height: 100%; background: var(--color-success); border-radius: 99px; }
.rate-fill.warn { background: var(--color-warning); }

.overdue-list { display: flex; flex-direction: column; gap: 8px; }
.overdue-item {
  display: flex; justify-content: space-between; align-items: center;
  padding: 12px 14px; border-radius: var(--radius-md);
  background: var(--color-error-subtle); border-left: 3px solid var(--color-error);
}
.overdue-title { font-size: 13.5px; font-weight: 600; color: var(--color-text-primary); margin-right: 12px; }
.overdue-executor { font-size: 12.5px; color: var(--color-text-secondary); }
.btn-xs {
  height: 28px; padding: 0 12px; border: 1px solid var(--color-border);
  border-radius: 6px; background: var(--color-bg-elevated); color: var(--color-text-primary); font-size: 12px; font-weight: 500;
}
</style>
