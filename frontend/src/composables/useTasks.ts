import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import request from '@/api'
import type { ApiResponse } from '@/types'
import { getReceivedDispatches, type DispatchView } from '@/api/dispatch'

interface TaskCard {
  key: string
  kind: 'instance' | 'execution'
  id: number
  sopId: number
  status: string
  sopTitle: string
  category: string
  periodText: string
  dispatcherName?: string
  startedAt?: string | null
  deadline?: string | null
  currentStep: number
  totalSteps: number
  startedAtMs: number
}

const parseDate = (dateStr: string | null | undefined): Date | null => {
  if (!dateStr || dateStr === 'null' || dateStr === 'undefined') return null
  const d = new Date(dateStr)
  return isNaN(d.getTime()) ? null : d
}

const formatPeriod = (start?: string | null, end?: string | null) => {
  const s = parseDate(start)
  const e = parseDate(end)
  if (!s || !e) return '单次执行'
  const fmt = (d: Date) => `${d.getMonth() + 1}/${d.getDate()}`
  return `${fmt(s)} ~ ${fmt(e)}`
}

export function useTasks() {
  const orgId = useAuthStore().currentOrgId
  const failed = ref(false)
  const LINK_WINDOW_MS = 2 * 60 * 1000
  const PAGE_SIZE = 100
  const router = useRouter()

  const loading = ref(true)
  const tasks = ref<TaskCard[]>([])
  const pendingList = computed(() => tasks.value.filter(t => t.status === 'pending'))
  const inProgressList = computed(() => tasks.value.filter(t => t.status === 'in_progress' || t.status === 'abnormal'))
  const overdueList = computed(() => tasks.value.filter(t => t.status === 'overdue'))
  const completedList = computed(() => tasks.value.filter(t => t.status === 'completed'))

  const openTask = (task: TaskCard) => {
    router.push(task.kind === 'instance' ? `/instance/${task.id}` : `/execution/${task.id}`)
  }

  const recordsOf = (res: any): any[] => {
    const data = res?.data
    if (Array.isArray(data)) return data
    return Array.isArray(data?.records) ? data.records : []
  }

  const loadTasks = async () => {
    loading.value = true
    failed.value = false
    try {
      const [instRes, execRes] = await Promise.all([
        request.get<unknown, ApiResponse<unknown>>('/instance/my', { params: { page: 1, pageSize: PAGE_SIZE } }),
        request.get<unknown, ApiResponse<unknown>>('/execution/my', { params: { page: 1, pageSize: PAGE_SIZE } }),
      ])
      if (instRes.code !== 200 || execRes.code !== 200) throw new Error('任务读取失败')
      const inSpace = (row: { orgId?: number | null }) => (row.orgId ?? null) === orgId
      const instances = recordsOf(instRes).filter(inSpace)
      const executions = recordsOf(execRes).filter(inSpace)
      const dispatchRes = await getReceivedDispatches().catch(() => null)
      const dispatchedBy = new Map<number, DispatchView>()
      if (dispatchRes && dispatchRes.code === 200 && Array.isArray(dispatchRes.data)) {
        dispatchRes.data.forEach((d) => { if (d.executionId) dispatchedBy.set(d.executionId, d) })
      }

      const decorate = (x: any, kind: TaskCard['kind'], periodText: string, dispatcherName?: string): TaskCard => {
        const started = parseDate(x.startedAt)
        return {
          key: `${kind}-${x.id}`,
          kind,
          id: x.id,
          sopId: x.sopId,
          status: x.status,
          sopTitle: x.sopTitle || '未命名 SOP',
          category: x.sopCategory || '',
          periodText,
          dispatcherName,
          startedAt: x.startedAt,
          deadline: x.deadline ?? x.periodEnd,
          currentStep: x.currentStep || 0,
          totalSteps: x.stepCount || 0,
          startedAtMs: started ? started.getTime() : 0,
        }
      }

      const instanceCards = instances
        .filter((i: any) => i.status !== 'cancelled')
        .map((i: any) => decorate(i, 'instance', formatPeriod(i.periodStart, i.periodEnd)))

      const executionCards = executions
        .filter((e: any) => e.status !== 'cancelled')
        .filter((e: any) => {
          if (e.instanceId) return false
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

      const rank = (t: TaskCard) => (t.status === 'completed' ? 1 : 0)
      tasks.value = [...instanceCards, ...executionCards]
        .sort((a, b) => rank(a) - rank(b) || b.startedAtMs - a.startedAtMs)
    } catch {
      failed.value = true
    } finally {
      loading.value = false
    }
  }

  onMounted(loadTasks)

  return { tasks, loading, failed, loadTasks, openTask, pendingList, inProgressList, overdueList, completedList }
}
