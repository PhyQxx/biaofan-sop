<template>
  <div class="execution-list-page">
    <!-- Header -->
    <header class="page-header">
      <div class="header-left">
        <h1>🛠 执行台</h1>
        <p class="subtitle">周期任务、派发任务与你发起的执行都在这里</p>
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
        <button class="btn-cta header-cta" @click="router.push('/')">＋ 发起执行</button>
      </div>
    </header>

    <!-- Navigation Tabs -->
    <nav class="tab-nav">
      <button
        v-for="t in tabs"
        :key="t.key"
        class="tab-btn"
        :class="{ active: tab === t.key }"
        @click="tab = t.key"
      >
        <span class="icon">{{ t.icon }}</span>
        <span class="text">{{ t.label }}</span>
        <span class="count" v-if="t.count !== undefined">{{ t.count }}</span>
      </button>
    </nav>

    <!-- Main Content -->
    <main class="content-area">
      <!-- Loading Skeleton -->
      <div v-if="loading" class="exec-grid skeleton">
        <div v-for="i in 6" :key="i" class="glass-card skeleton-card">
          <el-skeleton animated>
            <template #template>
              <el-skeleton-item variant="text" style="width: 30%; height: 12px; margin-bottom: 12px" />
              <el-skeleton-item variant="h3" style="width: 80%; height: 24px; margin-bottom: 20px" />
              <el-skeleton-item variant="text" style="width: 100%; height: 8px; margin-bottom: 8px" />
              <div style="display: flex; justify-content: space-between; margin-top: 20px">
                <el-skeleton-item variant="button" style="width: 80px; height: 32px" />
                <el-skeleton-item variant="circle" style="width: 32px; height: 32px" />
              </div>
            </template>
          </el-skeleton>
        </div>
      </div>

      <!-- Card Grid -->
      <div v-else-if="currentList.length" class="exec-grid">
        <div
          v-for="task in currentList"
          :key="task.key"
          class="glass-card exec-card"
          :class="task.status"
          @click="openTask(task)"
        >
          <div class="card-top">
            <span class="category-tag">{{ task.category || '通用' }}</span>
            <div class="status-indicator">
              <span class="dot"></span>
              {{ statusLabel(task.status) }}
            </div>
          </div>

          <h3 class="sop-title">{{ task.sopTitle }}</h3>

          <div class="card-meta">
            <div class="meta-item">
              <span class="icon">📅</span>
              <span class="text">{{ task.periodText }}</span>
            </div>
            <div class="meta-item" v-if="task.startedAt">
              <span class="icon">⏱️</span>
              <span class="text">已开始 {{ formatDate(task.startedAt) }}</span>
            </div>
            <div class="meta-item" v-if="task.dispatcherName">
              <span class="icon">👤</span>
              <span class="text">{{ task.dispatcherName }} 派发</span>
            </div>
            <div class="meta-item" v-if="task.deadline && task.status !== 'completed'">
              <span class="icon">⏰</span>
              <span class="text">截止 {{ formatDate(task.deadline) }}</span>
            </div>
          </div>

          <div class="card-footer">
            <div class="progress-section" v-if="task.status === 'in_progress' || task.status === 'abnormal'">
              <div class="progress-header">
                <span class="label">完成度</span>
                <span class="val">{{ task.currentStep }} / {{ task.totalSteps }}</span>
              </div>
              <div class="progress-bar-wrap">
                <div class="progress-bar-fill" :style="{ width: progressWidth(task) }"></div>
              </div>
            </div>
            <div class="progress-section" v-else-if="task.status === 'completed'">
              <div class="success-seal">已达成 ✓</div>
            </div>
            <div class="progress-section" v-else>
              <div class="pending-hint">{{ task.status === 'overdue' ? '已超过执行期限' : '等待开始执行...' }}</div>
            </div>

            <button class="btn-action">
              {{ task.status === 'completed' ? '回顾记录' : (task.status === 'abnormal' ? '查看情况' : '立即处理') }}
              <span class="arrow">→</span>
            </button>
          </div>
        </div>
      </div>

      <!-- Empty State -->
      <div v-else class="empty-state-modern">
        <div class="empty-glow"></div>
        <div class="empty-content">
          <div class="empty-icon-wrap">
            <span class="icon">✨</span>
          </div>
          <h3>当前列表空空如也</h3>
          <p>{{ emptySubText }}</p>
          <button v-if="tab === 'pending'" class="btn-cta" @click="router.push('/')">
            去工作台选择 SOP 执行
          </button>
          <button v-else class="btn-cta-secondary" @click="tab = 'pending'">
            查看待处理任务
          </button>
        </div>
      </div>
    </main>
  </div>
</template>

<script setup lang="ts">


/**
 * 执行台列表
 * 汇总两类任务，统一以卡片展示：
 * - 周期实例（/instance/my）：按日 / 周 / 月自动生成的任务
 * - 执行单（/execution/my）：派发给我的、以及我自己发起的单次执行
 */
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import request from '@/api'
import { getReceivedDispatches, type DispatchView } from '@/api/dispatch'

/** 列表中统一展示的任务卡片 */
interface TaskCard {
  key: string
  kind: 'instance' | 'execution'
  id: number
  sopId: number
  status: string
  sopTitle: string
  category: string
  periodText: string
  // 派发任务的派发人昵称
  dispatcherName?: string
  startedAt?: string | null
  deadline?: string | null
  currentStep: number
  totalSteps: number
  // 用于判断实例与其执行单是否为同一任务
  startedAtMs: number
}

/** 关联字段上线之前激活的实例没有 instanceId，对这部分历史数据按"同一 SOP 的执行单与实例在 2 分钟内先后开始"识别为同一任务 */
const LINK_WINDOW_MS = 2 * 60 * 1000
const PAGE_SIZE = 50

const router = useRouter()

const loading = ref(true)
const tasks = ref<TaskCard[]>([])
const tab = ref('pending')

const pendingList = computed(() => tasks.value.filter(t => t.status === 'pending'))
// 上报了异常的执行单在处理完成前不能继续，并入"进行中"提示用户
const inProgressList = computed(() => tasks.value.filter(t => t.status === 'in_progress' || t.status === 'abnormal'))
const overdueList = computed(() => tasks.value.filter(t => t.status === 'overdue'))
const completedList = computed(() => tasks.value.filter(t => t.status === 'completed'))

const tabs = computed(() => [
  { key: 'pending', label: '待执行', icon: '📥', count: pendingList.value.length },
  { key: 'in_progress', label: '进行中', icon: '⚡', count: inProgressList.value.length },
  { key: 'overdue', label: '已逾期', icon: '🚨', count: overdueList.value.length },
  { key: 'completed', label: '已完成', icon: '✅' }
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
    pending: '暂无待执行任务。发布 SOP 后，系统会按周期自动生成，也可以在工作台直接发起执行。',
    in_progress: '当前没有进行中的任务，去工作台发起一个流程吧。',
    overdue: '太棒了！目前没有任何逾期任务。',
    completed: '你还没有完成过任何 SOP 执行。'
  }
  return map[tab.value]
})

const STATUS_LABELS: Record<string, string> = {
  pending: '待开始', in_progress: '进行中', completed: '已完成', overdue: '已逾期', abnormal: '异常处理中'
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

const formatPeriod = (start?: string | null, end?: string | null) => {
  const s = parseDate(start)
  const e = parseDate(end)
  if (!s || !e) return '单次执行'
  const fmt = (d: Date) => `${d.getMonth() + 1}/${d.getDate()}`
  return `${fmt(s)} ~ ${fmt(e)}`
}

const progressWidth = (task: TaskCard) => {
  if (!task.totalSteps) return '0%'
  // 执行中 / 异常状态下 currentStep 指向下一个待完成的步骤
  const done = Math.max(0, task.currentStep - (task.status === 'completed' ? 0 : 1))
  return Math.round((done / task.totalSteps) * 100) + '%'
}

const openTask = (task: TaskCard) => {
  router.push(task.kind === 'instance' ? `/instance/${task.id}` : `/execution/${task.id}`)
}

/** 取出分页接口中的记录数组 */
const recordsOf = (res: any): any[] => {
  const data = res?.data
  if (Array.isArray(data)) return data
  return Array.isArray(data?.records) ? data.records : []
}

const loadTasks = async () => {
  loading.value = true
  try {
    const [instRes, execRes] = await Promise.all([
      request.get('/instance/my', { params: { page: 1, pageSize: PAGE_SIZE } }),
      request.get('/execution/my', { params: { page: 1, pageSize: PAGE_SIZE } }),
    ])
    const instances = recordsOf(instRes)
    const executions = recordsOf(execRes)
    // 派发给我的任务：用于在卡片上标注"组织派发"与派发人
    const dispatchRes = await getReceivedDispatches().catch(() => null)
    const dispatchedBy = new Map<number, DispatchView>()
    if (dispatchRes && dispatchRes.code === 200 && Array.isArray(dispatchRes.data)) {
      dispatchRes.data.forEach((d) => { if (d.executionId) dispatchedBy.set(d.executionId, d) })
    }

    // 并行补全 SOP 标题、分类与步骤数
    const sopMap: Record<number, any> = {}
    const sopIds = [...new Set([...instances, ...executions].map((x: any) => x.sopId).filter(Boolean))]
    await Promise.all(sopIds.map(async (sopId) => {
      try {
        const r: any = await request.get(`/sop/${sopId}`)
        if (r?.code === 200 && r.data) sopMap[sopId] = r.data
      } catch {
        // SOP 取不到时卡片上显示占位文案
      }
    }))

    const decorate = (x: any, kind: TaskCard['kind'], periodText: string, dispatcherName?: string): TaskCard => {
      const sop = sopMap[x.sopId]
      let totalSteps = 0
      try {
        totalSteps = sop?.content ? JSON.parse(sop.content).length : 0
      } catch { totalSteps = 0 }
      const started = parseDate(x.startedAt)
      return {
        key: `${kind}-${x.id}`,
        kind,
        id: x.id,
        sopId: x.sopId,
        status: x.status,
        sopTitle: sop?.title || '未命名 SOP',
        category: sop?.category || '',
        periodText,
        dispatcherName,
        startedAt: x.startedAt,
        deadline: x.deadline,
        currentStep: x.currentStep || 0,
        totalSteps,
        startedAtMs: started ? started.getTime() : 0,
      }
    }

    const instanceCards = instances
      .filter((i: any) => i.status !== 'cancelled')
      .map((i: any) => decorate(i, 'instance', formatPeriod(i.periodStart, i.periodEnd)))

    // 周期实例被激活时会生成一条对应的执行单（instanceId 指向该实例），两者是同一个任务，只保留实例卡片
    const executionCards = executions
      .filter((e: any) => e.status !== 'cancelled')
      .filter((e: any) => {
        if (e.instanceId) return false
        // 没有关联字段的历史数据按开始时间识别
        const execStartedAt = parseDate(e.startedAt)?.getTime() ?? 0
        const linkedToInstance = execStartedAt > 0 && instanceCards.some(
          i => i.sopId === e.sopId && i.startedAtMs > 0 && Math.abs(i.startedAtMs - execStartedAt) < LINK_WINDOW_MS
        )
        return !linkedToInstance
      })
      .map((e: any) => {
        const dispatch = dispatchedBy.get(e.id)
        return decorate(e, 'execution', dispatch ? '组织派发' : '单次执行', dispatch?.dispatcherName ?? undefined)
      })

    // 新任务排前面；已结束的排后面
    const rank = (t: TaskCard) => (t.status === 'completed' ? 1 : 0)
    tasks.value = [...instanceCards, ...executionCards]
      .sort((a, b) => rank(a) - rank(b) || b.startedAtMs - a.startedAtMs)
  } finally {
    loading.value = false
  }
}

onMounted(loadTasks)
</script>

<style scoped>
.header-right { display: flex; align-items: center; gap: 16px; }
.header-cta { margin: 0; }
.execution-list-page { padding: 0; max-width: 1200px; margin: 0; min-height: auto; }

/* Page Header */
.page-header { display: flex; justify-content: space-between; align-items: flex-end; margin-bottom: var(--space-xl); }
.page-header h1 { font-size: var(--font-size-4xl); font-weight: 800; margin: 0 0 4px 0; color: var(--color-text-primary); }
.subtitle { color: var(--color-text-secondary); font-size: var(--font-size-base); }

.stats-mini { display: flex; gap: 24px; }
.stat-item { display: flex; flex-direction: column; align-items: flex-end; }
.stat-item .val { font-size: 20px; font-weight: 800; color: var(--color-primary); }
.stat-item .label { font-size: 11px; font-weight: 600; color: var(--color-text-muted); text-transform: uppercase; }

/* Tabs */
.tab-nav { 
  display: flex; gap: 8px; margin-bottom: 32px; 
  padding: 6px; background: var(--color-bg-surface); 
  border-radius: 16px; width: fit-content;
}
.tab-btn {
  display: flex; align-items: center; gap: 8px; padding: 10px 18px;
  border: none; background: transparent; border-radius: 12px;
  font-size: 14px; font-weight: 600; color: var(--color-text-secondary);
  cursor: pointer; transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);
}
.tab-btn:hover { background: rgba(255,255,255,0.5); }
.tab-btn.active {
  background: white; color: var(--color-primary);
  box-shadow: 0 4px 12px rgba(0,0,0,0.05);
}
.tab-btn .count {
  background: var(--color-primary-subtle); color: var(--color-primary);
  padding: 2px 6px; border-radius: 6px; font-size: 11px;
}

/* Grid */
.exec-grid {
  display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
  gap: 14px;
}

/* Glass Card */
.glass-card {
  background: var(--color-bg-elevated); border: 1px solid var(--color-border);
  border-radius: var(--radius-lg); padding: var(--space-xl); transition: all 0.3s ease;
  position: relative; overflow: hidden; cursor: pointer;
}
.glass-card:hover { 
  transform: translateY(-6px); 
  box-shadow: 0 20px 40px rgba(0,0,0,0.08); 
  border-color: var(--color-primary);
}

.card-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.category-tag { font-size: 10px; font-weight: 800; text-transform: uppercase; color: var(--color-primary); background: var(--color-primary-subtle); padding: 4px 10px; border-radius: 8px; }

.status-indicator { display: flex; align-items: center; gap: 6px; font-size: 12px; font-weight: 600; }
.status-indicator .dot { width: 8px; height: 8px; border-radius: 50%; background: #ccc; }
.in_progress .status-indicator { color: var(--color-primary); }
.in_progress .status-indicator .dot { background: var(--color-primary); box-shadow: 0 0 10px var(--color-primary); animation: pulse 2s infinite; }
.completed .status-indicator { color: var(--color-success); }
.completed .status-indicator .dot { background: var(--color-success); }
.overdue .status-indicator { color: var(--color-error); }
.overdue .status-indicator .dot { background: var(--color-error); }

.sop-title { font-size: 20px; font-weight: 700; margin: 0 0 12px 0; line-height: 1.3; }

.card-meta { display: flex; flex-direction: column; gap: 8px; margin-bottom: 24px; }
.meta-item { display: flex; align-items: center; gap: 8px; font-size: 13px; color: var(--color-text-secondary); }

.card-footer { margin-top: auto; border-top: 1px solid var(--color-border); padding-top: 20px; }
.progress-section { margin-bottom: 16px; }
.progress-header { display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 12px; font-weight: 600; }
.progress-bar-wrap { height: 6px; background: var(--color-bg-surface); border-radius: 3px; overflow: hidden; }
.progress-bar-fill { height: 100%; background: linear-gradient(90deg, var(--color-primary), #7c3aed); border-radius: 3px; }

.success-seal { color: var(--color-success); font-weight: 700; font-style: italic; }
.pending-hint { color: var(--color-text-muted); font-size: 12px; }

.btn-action {
  width: 100%; height: 44px; border-radius: 12px; border: none;
  background: var(--color-bg-surface); color: var(--color-text-primary);
  font-weight: 700; font-size: 14px; display: flex; align-items: center;
  justify-content: center; gap: 10px; transition: all 0.2s;
}
.exec-card:hover .btn-action { background: var(--color-primary); color: white; }
.btn-action .arrow { opacity: 0; transition: transform 0.2s, opacity 0.2s; }
.exec-card:hover .btn-action .arrow { opacity: 1; transform: translateX(4px); }

/* Empty State Modern */
.empty-state-modern {
  position: relative; height: 400px; display: flex; align-items: center;
  justify-content: center; text-align: center; overflow: hidden;
  background: var(--color-bg-elevated); border-radius: 32px; border: 1px dashed var(--color-border);
}
.empty-glow {
  position: absolute; width: 300px; height: 300px; background: var(--color-primary-subtle);
  filter: blur(80px); border-radius: 50%; opacity: 0.5;
}
.empty-content { position: relative; z-index: 1; }
.empty-icon-wrap { font-size: 48px; margin-bottom: 20px; }
.empty-state-modern h3 { font-size: 22px; font-weight: 700; margin-bottom: 8px; }
.empty-state-modern p { color: var(--color-text-secondary); max-width: 400px; margin: 0 auto 24px; line-height: 1.6; }
.btn-cta { 
  background: var(--color-primary); color: white; border: none; padding: 12px 28px;
  border-radius: 16px; font-weight: 700; box-shadow: 0 10px 20px var(--color-primary-subtle);
}
.btn-cta-secondary {
  background: white; border: 1px solid var(--color-border); padding: 12px 28px;
  border-radius: 16px; font-weight: 700;
}

@keyframes pulse {
  0% { transform: scale(1); opacity: 1; }
  50% { transform: scale(1.5); opacity: 0.5; }
  100% { transform: scale(1); opacity: 1; }
}
@keyframes spin { to { transform: rotate(360deg); } }
</style>
