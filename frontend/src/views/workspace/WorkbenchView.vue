<template>
  <div v-if="loading" class="loading-state">
    <div class="ai-hero skeleton-hero">
      <el-skeleton variant="text" width="240px" height="28px" />
    </div>
    <div class="kpi-grid">
      <div class="card kpi-card" v-for="i in 4" :key="i">
        <el-skeleton :rows="2" animated />
      </div>
    </div>
    <el-skeleton :rows="6" animated />
  </div>

  <div v-else class="workbench-page">
    <!-- AI Quick-Start Hero Bar -->
    <section class="ai-hero" :class="{ 'org-mode': !!currentOrgId }">
      <div class="ai-hero-text">
        <h2>{{ greeting }}，{{ user?.username || '朋友' }} · {{ currentOrg ? currentOrg.name : '个人私有空间' }}</h2>
        <p v-if="currentOrg">当前正在协同浏览「{{ currentOrg.name }}」组织空间，可快速生成或执行团队标准流程</p>
        <p v-else>输入目标一键生成标准 SOP，或直接处理今日待执行任务</p>
      </div>
      <div class="ai-hero-actions">
        <button class="btn-ai-start" @click="router.push('/sop/new')">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <path d="m12 3-1.912 5.813a2 2 0 0 1-1.275 1.275L3 12l5.813 1.912a2 2 0 0 1 1.275 1.275L12 21l1.912-5.813a2 2 0 0 1 1.275-1.275L21 12l-5.813-1.912a2 2 0 0 1-1.275-1.275L12 3Z" />
          </svg>
          <span>{{ currentOrg ? '创建组织 SOP' : '创建新 SOP' }}</span>
        </button>
        <button class="btn-secondary-hero" @click="router.push('/marketplace')">模板市场</button>
      </div>
    </section>

    <!-- 4 KPI Cards -->
    <section class="kpi-grid">
      <div class="card kpi-card" @click="router.push('/sops')">
        <div class="kpi-top">
          <span>{{ currentOrg ? '组织 SOP' : '我的 SOP' }}</span>
          <span class="kpi-tag primary">库</span>
        </div>
        <div class="kpi-val">{{ total }}</div>
      </div>

      <div class="card kpi-card" @click="router.push('/execution')">
        <div class="kpi-top">
          <span>待执行任务</span>
          <span class="kpi-tag info">待办</span>
        </div>
        <div class="kpi-val primary">{{ pendingExec }}</div>
      </div>

      <div class="card kpi-card" @click="router.push('/execution')">
        <div class="kpi-top">
          <span>执行中</span>
          <span class="kpi-tag warning">进行中</span>
        </div>
        <div class="kpi-val warning">{{ inProgressExec }}</div>
      </div>

      <div class="card kpi-card" @click="router.push('/stats')">
        <div class="kpi-top">
          <span>任务完成率</span>
          <span class="kpi-tag success">健康度</span>
        </div>
        <div class="kpi-val success">{{ completedRate }}%</div>
      </div>
    </section>

    <!-- Bento 2-Column Workspace -->
    <div class="bento-grid">
      <!-- Left: Focus Tasks + Recent SOPs -->
      <div class="bento-main">
        <!-- Today's Focus Tasks -->
        <section class="card section-card" v-if="focusTasks.length > 0">
          <div class="section-header">
            <h3>今日焦点任务</h3>
            <button class="btn-link" @click="router.push('/execution')">进入执行台 →</button>
          </div>
          <div class="focus-list">
            <div
              v-for="task in focusTasks"
              :key="task.id"
              class="focus-row"
              @click="router.push(`/instance/${task.id}`)"
            >
              <div class="focus-left">
                <span class="focus-bar" :class="task.status"></span>
                <div class="focus-info">
                  <div class="focus-title">{{ task.sopTitle || '周期执行任务' }}</div>
                  <div class="focus-meta">
                    <span>{{ task.sopCategory || '通用' }}</span>
                    <span>•</span>
                    <span>{{ task.status === 'in_progress' ? '进行中' : '待开始' }}</span>
                  </div>
                </div>
              </div>
              <button class="btn-exec-sm">
                {{ task.status === 'in_progress' ? '继续执行' : '立即开始' }}
              </button>
            </div>
          </div>
        </section>

        <!-- Recent SOPs -->
        <section class="section-block">
          <div class="section-header">
            <h3>{{ currentOrg ? '组织最近编辑' : '最近编辑的 SOP' }}</h3>
            <button class="btn-secondary-sm" @click="router.push('/sops')">查看全部</button>
          </div>

          <div class="sop-grid" v-if="sops.length">
            <div v-for="sop in sops" :key="sop.id" class="card sop-card" @click="router.push(`/sop/${sop.id}/edit`)">
              <div class="sop-card-top">
                <span class="sop-cat">
                  {{ sop.category || '通用' }}
                  <template v-if="sop.period && sop.period !== 'none'">
                    · {{ ({ daily: '每天', weekly: '每周', monthly: '每月', yearly: '每年' } as Record<string, string>)[sop.period] }}
                  </template>
                </span>
                <span class="sop-status" :class="sop.status">{{ sop.status === 'published' ? '已发布' : '草稿' }}</span>
              </div>
              <h4 class="sop-title">{{ sop.title }}</h4>
              <p class="sop-desc">{{ sop.description || '暂无描述' }}</p>
              <div class="sop-footer">
                <span class="sop-date">更新于 {{ formatDate(sop.updatedAt) }}</span>
                <div class="sop-actions" @click.stop>
                  <button class="btn-xs" @click="router.push(`/sop/${sop.id}/versions`)">版本</button>
                  <button class="btn-xs" @click="router.push(`/sop/${sop.id}/edit`)">编辑</button>
                  <button
                    class="btn-xs btn-start"
                    v-if="sop.status === 'published'"
                    :disabled="startingId !== null"
                    @click="startExecution(sop)"
                  >
                    {{ startingId === sop.id ? '启动中...' : '执行' }}
                  </button>
                </div>
              </div>
            </div>
          </div>

          <div v-else class="card empty-state">
            <p v-if="currentOrg">该组织暂无 SOP，点击右上角「新建 SOP」开始协作吧！</p>
            <p v-else>还没有 SOP，创建一个开始你的标准化工作流！</p>
          </div>
        </section>
      </div>

      <!-- Right: Quick Navigation & Space Panel -->
      <aside class="bento-side">
        <div class="card side-card">
          <h3>快捷入口</h3>
          <div class="quick-links">
            <div class="quick-link" @click="router.push('/execution')">
              <span class="ql-title">执行台</span>
              <span class="ql-sub">查看周期与派发任务</span>
            </div>
            <div class="quick-link" @click="router.push('/marketplace')">
              <span class="ql-title">模板市场</span>
              <span class="ql-sub">一键复用行业标准流程</span>
            </div>
            <div class="quick-link" v-if="currentOrgId" @click="router.push('/org/team')">
              <span class="ql-title">团队看板</span>
              <span class="ql-sub">成员完成率与逾期追踪</span>
            </div>
            <div class="quick-link" @click="router.push('/profile')">
              <span class="ql-title">成长与徽章</span>
              <span class="ql-sub">查看积分等级与兑换商城</span>
            </div>
          </div>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * PC 端工作台首页 - Bento 布局 + 焦点任务直达
 */
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useSopStore } from '@/stores/sop'
import request from '@/api'

const router = useRouter()
const authStore = useAuthStore()
const sopStore = useSopStore()

const loading = ref(true)
const user = computed(() => authStore.userInfo)
const currentOrgId = computed(() => authStore.currentOrgId)
const currentOrg = computed(() => authStore.currentOrg)

const sops = ref<any[]>([])
const focusTasks = ref<any[]>([])
const total = ref(0)
const pendingExec = ref(0)
const inProgressExec = ref(0)
const completedRate = ref(0)
const startingId = ref<number | null>(null)

const startExecution = async (sop: any) => {
  if (startingId.value !== null) return
  startingId.value = sop.id
  try {
    const instRes: any = await request.get('/instance/my', { params: { page: 1, pageSize: 50 } })
    const insts = instRes.code === 200 && Array.isArray(instRes.data?.records) ? instRes.data.records : []
    const ongoing = insts.find((i: any) => i.sopId === sop.id && (i.status === 'pending' || i.status === 'in_progress'))
    if (ongoing) {
      router.push(`/instance/${ongoing.id}`)
      return
    }
    const res: any = await request.post(`/execution/start/${sop.id}`)
    if (res.code === 200 && res.data?.id) {
      router.push(`/execution/${res.data.id}`)
    } else {
      ElMessage.error(res.message || '发起执行失败')
    }
  } catch {
    ElMessage.error('发起执行失败')
  } finally {
    startingId.value = null
  }
}

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 12) return '上午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

const formatDate = (d: string) => {
  if (!d) return '-'
  const date = new Date(d)
  return `${date.getMonth() + 1}/${date.getDate()} ${date.getHours()}:${String(date.getMinutes()).padStart(2, '0')}`
}

const fetchData = async () => {
  loading.value = true
  try {
    const res: any = await sopStore.fetchMySops(1, 6, currentOrgId.value)
    if (res.code === 200) {
      sops.value = res.data.records || []
      total.value = res.data.total || 0
    }
    try {
      const instRes: any = await request.get('/instance/my', { params: { orgId: currentOrgId.value } })
      if (instRes.code === 200) {
        const insts = Array.isArray(instRes.data?.records) ? instRes.data.records : []
        const pending = insts.filter((e: any) => e.status === 'pending')
        const inProg = insts.filter((e: any) => e.status === 'in_progress')
        pendingExec.value = pending.length
        inProgressExec.value = inProg.length
        focusTasks.value = [...inProg, ...pending].slice(0, 4)
        const completed = insts.filter((e: any) => e.status === 'completed').length
        completedRate.value = insts.length ? Math.round((completed / insts.length) * 100) : 0
      }
    } catch (e) {
      console.error('[WorkbenchView] fetchStats failed:', e)
    }
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  if (!authStore.userInfo) {
    await authStore.fetchMe()
  }
  await fetchData()
})

watch(() => currentOrgId.value, () => {
  fetchData()
})
</script>

<style scoped>
.workbench-page { display: flex; flex-direction: column; gap: 20px; }

/* AI Hero */
.ai-hero {
  background: linear-gradient(135deg, rgba(79, 70, 229, 0.08), rgba(124, 58, 237, 0.05));
  border: 1px solid var(--color-primary-border);
  border-radius: var(--radius-xl);
  padding: 22px 26px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  flex-wrap: wrap;
}
.ai-hero.org-mode {
  background: linear-gradient(135deg, rgba(14, 165, 233, 0.08), rgba(79, 70, 229, 0.06));
}
.ai-hero-text h2 { font-size: 19px; font-weight: 700; color: var(--color-text-primary); margin-bottom: 4px; }
.ai-hero-text p { font-size: 13.5px; color: var(--color-text-secondary); }
.ai-hero-actions { display: flex; gap: 10px; }

.btn-ai-start {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 38px;
  padding: 0 18px;
  background: linear-gradient(135deg, #4F46E5, #7C3AED);
  color: #fff;
  border: none;
  border-radius: var(--radius-md);
  font-size: 13.5px;
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(79, 70, 229, 0.28);
  transition: filter 0.15s;
}
.btn-ai-start:hover { filter: brightness(1.06); }

.btn-secondary-hero {
  height: 38px;
  padding: 0 16px;
  background: var(--color-bg-elevated);
  color: var(--color-text-primary);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  font-size: 13.5px;
  font-weight: 600;
}
.btn-secondary-hero:hover { background: var(--color-bg-hover); }

/* KPI Grid */
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14px;
}
.kpi-card {
  padding: 16px 18px;
  cursor: pointer;
  transition: border-color 0.15s, transform 0.15s;
}
.kpi-card:hover { border-color: var(--color-primary-border); transform: translateY(-1px); }
.kpi-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--color-text-secondary);
  margin-bottom: 8px;
}
.kpi-tag {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 99px;
}
.kpi-tag.primary { background: var(--color-primary-subtle); color: var(--color-primary); }
.kpi-tag.info { background: var(--info-bg, rgba(14, 165, 233, 0.12)); color: var(--color-info); }
.kpi-tag.warning { background: var(--color-warning-subtle); color: var(--color-warning); }
.kpi-tag.success { background: var(--color-success-subtle); color: var(--color-success); }

.kpi-val { font-size: 26px; font-weight: 700; color: var(--color-text-primary); letter-spacing: -0.02em; }
.kpi-val.primary { color: var(--color-primary); }
.kpi-val.warning { color: var(--color-warning); }
.kpi-val.success { color: var(--color-success); }

/* Bento 2-Col */
.bento-grid {
  display: grid;
  grid-template-columns: 1.6fr 0.9fr;
  gap: 18px;
  align-items: start;
}
.bento-main { display: flex; flex-direction: column; gap: 20px; min-width: 0; }

.section-card { padding: 18px 20px; }
.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 14px;
}
.section-header h3 { font-size: 15.5px; font-weight: 700; color: var(--color-text-primary); }
.btn-link { background: none; border: none; color: var(--color-primary); font-size: 13px; font-weight: 600; cursor: pointer; }
.btn-secondary-sm {
  height: 30px;
  padding: 0 12px;
  background: var(--color-bg-elevated);
  border: 1px solid var(--color-border);
  border-radius: 7px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--color-text-secondary);
}
.btn-secondary-sm:hover { background: var(--color-bg-hover); color: var(--color-text-primary); }

/* Focus Tasks */
.focus-list { display: flex; flex-direction: column; gap: 8px; }
.focus-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 11px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  cursor: pointer;
  transition: all 0.15s;
}
.focus-row:hover { border-color: var(--color-primary-border); background: var(--color-bg-elevated); }
.focus-left { display: flex; align-items: center; gap: 12px; min-width: 0; }
.focus-bar { width: 4px; height: 28px; border-radius: 2px; background: var(--color-warning); flex-shrink: 0; }
.focus-bar.in_progress { background: var(--color-primary); }
.focus-title { font-size: 13.5px; font-weight: 600; color: var(--color-text-primary); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.focus-meta { font-size: 12px; color: var(--color-text-muted); display: flex; gap: 6px; }
.btn-exec-sm {
  height: 28px;
  padding: 0 12px;
  border-radius: 6px;
  border: none;
  background: var(--color-primary);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  flex-shrink: 0;
}

/* SOP Grid */
.sop-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: 12px; }
.sop-card {
  padding: 16px;
  cursor: pointer;
  transition: border-color 0.15s, box-shadow 0.15s;
  display: flex;
  flex-direction: column;
}
.sop-card:hover { border-color: var(--color-primary-border); box-shadow: var(--shadow-sm); }
.sop-card-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.sop-cat { font-size: 11.5px; font-weight: 600; color: var(--color-primary); background: var(--color-primary-subtle); padding: 2px 8px; border-radius: 99px; }
.sop-status { font-size: 11px; font-weight: 600; padding: 2px 8px; border-radius: 99px; }
.sop-status.published { background: var(--color-success-subtle); color: var(--color-success); }
.sop-status.draft { background: var(--color-bg-surface); color: var(--color-text-muted); }
.sop-title { font-size: 14.5px; font-weight: 700; color: var(--color-text-primary); margin-bottom: 6px; }
.sop-desc {
  font-size: 12.5px;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  margin-bottom: 12px;
}
.sop-footer {
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid var(--color-border);
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.sop-date { font-size: 11.5px; color: var(--color-text-muted); }
.sop-actions { display: flex; gap: 5px; }
.btn-xs {
  height: 25px;
  padding: 0 9px;
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  font-size: 11.5px;
  font-weight: 500;
}
.btn-xs:hover { color: var(--color-text-primary); border-color: var(--color-border-hover); }
.btn-start { background: var(--color-primary-subtle); color: var(--color-primary); border-color: var(--color-primary-border); }

.empty-state { padding: 40px; text-align: center; color: var(--color-text-muted); }

/* Right Side */
.side-card { padding: 18px 20px; }
.side-card h3 { font-size: 15px; font-weight: 700; margin-bottom: 12px; }
.quick-links { display: flex; flex-direction: column; gap: 8px; }
.quick-link {
  padding: 11px 14px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  cursor: pointer;
  transition: all 0.15s;
}
.quick-link:hover { border-color: var(--color-primary-border); background: var(--color-bg-elevated); }
.ql-title { display: block; font-size: 13.5px; font-weight: 600; color: var(--color-text-primary); }
.ql-sub { display: block; font-size: 12px; color: var(--color-text-muted); margin-top: 2px; }

@media (max-width: 1024px) {
  .kpi-grid { grid-template-columns: repeat(2, 1fr); }
  .bento-grid { grid-template-columns: 1fr; }
}
</style>
