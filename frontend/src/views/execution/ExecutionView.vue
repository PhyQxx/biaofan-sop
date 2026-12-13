<template>
  <div class="execution-list-page">
    <StartExecution ref="picker" :tasks="tasks" />
    <header class="page-header">
      <div>
        <h1>执行台</h1>
        <p class="subtitle">周期任务、派发任务与自主发起的执行都在这里</p>
      </div>
      <div class="header-right">
        <div class="stats-mini">
          <div class="stat-item">
            <span class="val">{{ inProgressList.length }}</span>
            <span class="label">进行中</span>
          </div>
          <div class="stat-item">
            <span class="val">{{ pendingList.length }}</span>
            <span class="label">待开始</span>
          </div>
        </div>
        <button class="btn-primary" @click="picker?.open()">+ 发起执行</button>
      </div>
    </header>

    <nav class="tab-nav">
      <button
        v-for="t in tabs"
        :key="t.key"
        class="tab-btn"
        :class="{ active: tab === t.key }"
        @click="tab = t.key"
      >
        <span>{{ t.label }}</span>
        <span class="count" v-if="t.count !== undefined">{{ t.count }}</span>
      </button>
    </nav>

    <main>
      <div v-if="loading" class="exec-grid">
        <div v-for="i in 6" :key="i" class="card exec-card">
          <el-skeleton :rows="4" animated />
        </div>
      </div>

      <div v-else-if="failed" class="card empty-state">读取任务失败 <button class="btn-secondary" @click="loadTasks">重试</button></div>
      <div v-else-if="currentList.length" class="exec-grid">
        <div
          v-for="task in currentList"
          :key="task.key"
          class="card exec-card"
          :class="task.status"
          @click="openTask(task)"
        >
          <div class="card-top">
            <span class="category-tag">{{ task.category || '通用' }}</span>
            <span class="status-pill" :class="task.status">{{ statusLabel(task.status) }}</span>
          </div>

          <h3 class="sop-title">{{ task.sopTitle }}</h3>

          <div class="card-meta">
            <div class="meta-item">周期/来源：{{ task.periodText }}</div>
            <div class="meta-item" v-if="task.dispatcherName">派发人：{{ task.dispatcherName }}</div>
            <div class="meta-item" v-if="task.deadline && task.status !== 'completed'">截止：{{ formatDate(task.deadline) }}</div>
          </div>

          <div class="card-footer">
            <div class="progress-section" v-if="task.status === 'in_progress' || task.status === 'abnormal'">
              <div class="progress-header">
                <span>完成度</span>
                <span>{{ task.currentStep }} / {{ task.totalSteps }}</span>
              </div>
              <div class="progress-bar-wrap">
                <div class="progress-bar-fill" :style="{ width: progressWidth(task) }"></div>
              </div>
            </div>
            <div class="progress-section" v-else-if="task.status === 'completed'">
              <div class="success-seal">已完成 ✓</div>
            </div>
            <div class="progress-section" v-else>
              <div class="pending-hint">{{ task.status === 'overdue' ? '已超过执行期限' : '等待开始执行' }}</div>
            </div>

            <button class="btn-action" @click.stop="openTask(task)">
              {{ task.status === 'completed' ? '回顾记录' : (task.status === 'abnormal' ? '查看情况' : '进入执行 →') }}
            </button>
          </div>
        </div>
      </div>

      <div v-else class="card empty-state">
        <h3>当前列表暂无任务</h3>
        <p>{{ emptySubText }}</p>
        <button v-if="tab === 'pending'" class="btn-primary" @click="picker?.open()">选择 SOP 执行</button>
        <button v-else class="btn-secondary" @click="tab = 'pending'">查看待执行任务</button>
      </div>
    </main>
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { useTasks } from '@/composables/useTasks'
import StartExecution from '@/components/StartExecution.vue'

const { tasks, loading, failed, loadTasks, openTask, pendingList, inProgressList, overdueList, completedList } = useTasks()
type TaskCard = typeof tasks.value[number]
const tab = ref('pending')
const picker = ref<InstanceType<typeof StartExecution>>()
const tabs = computed(() => [
  { key: 'pending', label: '待执行', count: pendingList.value.length },
  { key: 'in_progress', label: '进行中', count: inProgressList.value.length },
  { key: 'overdue', label: '已逾期', count: overdueList.value.length },
  { key: 'completed', label: '已完成' },
])

const currentList = computed(() => {
  switch (tab.value) {
    case 'pending': return pendingList.value
    case 'in_progress': return inProgressList.value
    case 'overdue': return overdueList.value
    case 'completed': return completedList.value
    default: return []
  }
})

const emptySubText = computed(() => {
  const map: Record<string, string> = {
    pending: '暂无待执行任务。发布 SOP 后，系统会按周期自动生成，也可以直接发起执行。',
    in_progress: '当前没有进行中的任务，可以直接选择 SOP 发起执行。',
    overdue: '目前没有任何逾期任务，继续保持。',
    completed: '你还没有完成过任何 SOP 执行。',
  }
  return map[tab.value]
})

const STATUS_LABELS: Record<string, string> = {
  pending: '待开始', in_progress: '进行中', completed: '已完成', overdue: '已逾期', abnormal: '异常处理中',
}
const statusLabel = (s: string) => STATUS_LABELS[s] || s

const parseDate = (dateStr: string | null | undefined): Date | null => {
  if (!dateStr || dateStr === 'null' || dateStr === 'undefined') return null
  const d = new Date(dateStr)
  return isNaN(d.getTime()) ? null : d
}

const formatDate = (d?: string | null) => {
  const parsed = parseDate(d)
  if (!parsed) return ''
  return parsed.toLocaleDateString('zh-CN', { month: '2-digit', day: '2-digit' })
}

const progressWidth = (task: TaskCard) => {
  if (!task.totalSteps) return '0%'
  const done = Math.max(0, task.currentStep - (task.status === 'completed' ? 0 : 1))
  return Math.round((done / task.totalSteps) * 100) + '%'
}

</script>

<style scoped>
.execution-list-page { display: flex; flex-direction: column; gap: 18px; }
.page-header { display: flex; justify-content: space-between; align-items: flex-end; flex-wrap: wrap; gap: 14px; }
.page-header h1 { font-size: 22px; font-weight: 700; color: var(--color-text-primary); margin: 0 0 2px; }
.subtitle { color: var(--color-text-secondary); font-size: 13px; margin: 0; }
.header-right { display: flex; align-items: center; gap: 18px; }
.stats-mini { display: flex; gap: 18px; }
.stat-item { display: flex; flex-direction: column; align-items: flex-end; }
.stat-item .val { font-size: 18px; font-weight: 700; color: var(--color-primary); }
.stat-item .label { font-size: 11px; color: var(--color-text-muted); }

.btn-primary {
  height: 36px; padding: 0 16px; background: var(--color-primary); color: #fff;
  border: none; border-radius: 8px; font-size: 13px; font-weight: 600;
}
.btn-secondary {
  height: 36px; padding: 0 16px; background: var(--color-bg-elevated); color: var(--color-text-primary);
  border: 1px solid var(--color-border); border-radius: 8px; font-size: 13px; font-weight: 600;
}

.tab-nav {
  display: inline-flex; gap: 4px; padding: 4px;
  background: var(--color-bg-surface); border: 1px solid var(--color-border);
  border-radius: 10px; width: fit-content;
}
.tab-btn {
  display: flex; align-items: center; gap: 7px; padding: 7px 14px;
  border: none; background: transparent; border-radius: 7px;
  font-size: 13px; font-weight: 600; color: var(--color-text-secondary);
}
.tab-btn.active { background: var(--color-bg-elevated); color: var(--color-text-primary); box-shadow: var(--shadow-xs); }
.tab-btn .count {
  background: var(--color-primary-subtle); color: var(--color-primary);
  padding: 1px 7px; border-radius: 99px; font-size: 11px;
}

.exec-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 14px; }
.exec-card {
  padding: 18px; display: flex; flex-direction: column; gap: 12px;
  cursor: pointer; transition: border-color 0.15s, transform 0.15s, box-shadow 0.15s;
}
.exec-card:hover { border-color: var(--color-primary); transform: translateY(-2px); box-shadow: var(--shadow-md); }

.card-top { display: flex; justify-content: space-between; align-items: center; }
.category-tag { font-size: 11.5px; font-weight: 600; color: var(--color-primary); background: var(--color-primary-subtle); padding: 2px 9px; border-radius: 99px; }
.status-pill { font-size: 11.5px; font-weight: 600; padding: 2px 9px; border-radius: 99px; background: var(--color-bg-surface); color: var(--color-text-secondary); }
.status-pill.in_progress { background: var(--color-primary-subtle); color: var(--color-primary); }
.status-pill.completed { background: var(--color-success-subtle); color: var(--color-success); }
.status-pill.overdue { background: var(--color-error-subtle); color: var(--color-error); }

.sop-title { font-size: 16px; font-weight: 700; color: var(--color-text-primary); margin: 0; line-height: 1.4; }
.card-meta { display: flex; flex-direction: column; gap: 4px; font-size: 12.5px; color: var(--color-text-secondary); }

.card-footer { margin-top: auto; padding-top: 12px; border-top: 1px solid var(--color-border); display: flex; flex-direction: column; gap: 12px; }
.progress-header { display: flex; justify-content: space-between; font-size: 12px; color: var(--color-text-secondary); margin-bottom: 6px; }
.progress-bar-wrap { height: 6px; background: var(--color-bg-surface); border-radius: 99px; overflow: hidden; }
.progress-bar-fill { height: 100%; background: var(--color-primary); border-radius: 99px; }
.success-seal { font-size: 12.5px; font-weight: 600; color: var(--color-success); }
.pending-hint { font-size: 12.5px; color: var(--color-text-muted); }

.btn-action {
  width: 100%; height: 36px; border-radius: 8px; border: 1px solid var(--color-border);
  background: var(--color-bg-surface); color: var(--color-text-primary); font-size: 13px; font-weight: 600;
  transition: all 0.15s;
}
.exec-card:hover .btn-action { background: var(--color-primary); color: #fff; border-color: var(--color-primary); }

.empty-state { padding: 56px 24px; text-align: center; }
.empty-state h3 { font-size: 17px; font-weight: 700; margin-bottom: 6px; }
.empty-state p { font-size: 13.5px; color: var(--color-text-secondary); max-width: 420px; margin: 0 auto 18px; }
</style>
