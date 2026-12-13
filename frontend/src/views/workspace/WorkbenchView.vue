<template>
  <StartExecution ref="picker" :tasks="tasks" />
  <header class="page-header">
    <div>
      <h1>{{ greeting }}，{{ auth.userInfo?.username }}</h1>
      <p class="page-desc">{{ date }}　/　{{ auth.currentOrg?.name || '个人空间' }}</p>
    </div>
    <div class="actions">
      <router-link to="/sop/new" class="btn-secondary">新建 SOP</router-link>
      <button class="btn-primary" :disabled="loading || failed" @click="picker?.open()">＋ 发起执行</button>
    </div>
  </header>
  <div class="workspace">
    <div>
      <section class="spotlight card">
        <el-skeleton v-if="loading" :rows="3" animated/>
        <template v-else-if="failed">
          <h2>暂时无法读取任务</h2>
          <button class="btn-primary" @click="loadTasks">重新加载</button>
        </template>
        <template v-else-if="focus">
          <div class="meta"><b>{{ action(focus.status) }}</b>{{ focus.dispatcherName ? focus.dispatcherName + ' 派发' : focus.periodText }}</div>
          <h2>{{ focus.sopTitle }}</h2>
          <p>{{ focus.totalSteps ? '第 ' + (focus.currentStep || 1) + ' / ' + focus.totalSteps + ' 步' : focus.category }}
            {{ focus.deadline ? '　' + formatTime(focus.deadline) + ' 截止' : '' }}</p>
          <button class="btn-primary" @click="openTask(focus)">{{ action(focus.status) }}　→</button>
          <div v-if="focus.totalSteps" class="orb"><el-progress type="circle" :percentage="percent" :width="110" :stroke-width="7" color="#fff"/></div>
        </template>
        <template v-else>
          <span class="meta">当前空间</span>
          <h2>暂无待办任务</h2>
          <p>选择一个已发布流程，或从模板开始创建。</p>
          <router-link class="btn-primary" to="/marketplace">浏览模板市场　→</router-link>
        </template>
      </section>
      <section class="card block">
        <div class="between"><h2>接下来</h2><router-link to="/execution">全部任务 ›</router-link></div>
        <button v-for="task in upcoming.slice(1, 6)" :key="task.key" class="entry" @click="openTask(task)">
          <el-icon><Tickets/></el-icon>
          <span>{{ task.sopTitle }}<small>{{ task.deadline ? formatTime(task.deadline) + ' 截止 · ' : '' }}{{ task.periodText }}</small></span>
          <b>{{ action(task.status) }}</b>
        </button>
        <p v-if="!loading && upcoming.length < 2" class="quiet">{{ failed ? '连接失败，请重试' : '没有更多待办' }}</p>
      </section>
    </div>
    <aside>
      <section class="card block">
        <div class="between"><h2>最近的 SOP</h2><router-link to="/sops">查看全部 ›</router-link></div>
        <router-link v-for="sop in sops" :key="sop.id" :to="'/sop/' + sop.id + '/edit'" class="entry">
          <el-icon><Document/></el-icon><span>{{ sop.title }}</span><el-icon><ArrowRight/></el-icon>
        </router-link>
        <router-link v-if="!sops.length" class="entry" to="/sop/new">＋ 创建第一个 SOP</router-link>
      </section>
      <GrowthPanel compact/>
      <section class="card block shortcuts">
        <router-link to="/marketplace">模板市场</router-link><router-link to="/user/favorites">我的收藏</router-link>
        <router-link to="/leaderboard">排行榜</router-link><router-link to="/stats">数据统计</router-link>
      </section>
    </aside>
  </div>
</template>
<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { ArrowRight, Document, Tickets } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useSopStore } from '@/stores/sop'
import { useTasks } from '@/composables/useTasks'
import StartExecution from '@/components/StartExecution.vue'
import GrowthPanel from '@/components/gamification/GrowthPanel.vue'
import type { Sop } from '@/types'

const auth = useAuthStore()
const store = useSopStore()
const { tasks, loading, failed, loadTasks, openTask } = useTasks()
const sops = ref<Sop[]>([])
const picker = ref<InstanceType<typeof StartExecution>>()
const now = new Date()
const greeting = now.getHours() < 12 ? '早上好' : now.getHours() < 18 ? '下午好' : '晚上好'
const date = now.toLocaleDateString('zh-CN', { month:'long', day:'numeric', weekday:'long' })
const formatTime = (s:string) => new Date(s).toLocaleString('zh-CN', { month:'numeric', day:'numeric', hour:'2-digit', minute:'2-digit' })
const actions: Record<string, string> = { in_progress:'继续执行', pending:'开始执行', abnormal:'查看异常', overdue:'查看逾期' }
const action = (s:string) => actions[s]
const upcoming = computed(() => tasks.value.filter(t => action(t.status)).sort((a, b) => {
  const rank = (status:string) => ['in_progress', 'overdue', 'abnormal', 'pending'].indexOf(status)
  return rank(a.status) - rank(b.status) || (a.deadline || 'z').localeCompare(b.deadline || 'z')
}))
const focus = computed(() => upcoming.value[0])
const percent = computed(() => {
  const t = focus.value
  return t?.totalSteps ? Math.max(0, Math.min(100, Math.round((t.currentStep - 1) / t.totalSteps * 100))) : 0
})
onMounted(async () => {
  const result = await store.fetchMySops(1, 4, auth.currentOrgId).catch(() => null)
  if (result?.code === 200) sops.value = result.data.records
})
</script>
<style scoped>
.workspace {display:grid; grid-template-columns:minmax(0,2.12fr) minmax(310px,1fr);gap:22px}
.workspace>*,.entry span {min-width:0}
.workspace .card+.card {margin-top:20px}
.actions,.between,.entry,.meta,.shortcuts {display:flex;align-items:center;gap:12px}
.between,.shortcuts {justify-content:space-between;flex-wrap:wrap}
.between {margin-bottom:12px}
.between a,.shortcuts a {color:var(--color-primary);font-weight:550}
.workspace .spotlight {position:relative;isolation:isolate;overflow:hidden;padding:30px 32% 30px 30px;background:linear-gradient(130deg,var(--color-bg-elevated),var(--color-primary-light));min-height:232px}
.spotlight::before {content:"";position:absolute;inset:0;background:url('/waves.svg') center/100% 100% no-repeat;mask-image:linear-gradient(90deg,transparent 15%,black 70%);z-index:-1}
.spotlight h2 {font-size:25px;margin:12px 0 4px;overflow-wrap:anywhere}
.spotlight .btn-primary {margin-top:22px}
.meta,.quiet,.entry small,.spotlight p {color:var(--color-text-secondary);font-size:13px}
.meta b,.entry b {background:var(--color-primary-light);color:var(--color-primary);border-radius:24px;padding:5px 12px;white-space:nowrap}
.orb {position:absolute;right:8%;top:50%;transform:translateY(-50%);border-radius:50%;padding:14px;line-height:0;background:#4770cc52;backdrop-filter:blur(15px);box-shadow:0 12px 34px #0e3cab26,inset 1px 3px 6px #fffe,inset -1px -1px 3px #fff9}
.orb :deep(.el-progress__text) {color:white;font-size:26px!important;font-weight:700}
.orb :deep(.el-progress-circle__track) {stroke:#ffffff70}
.block {padding:22px 24px}
.block h2 {font-size:18px}
.entry {width:100%;border:0;border-top:1px solid var(--color-border);padding:15px 0;text-align:left;color:inherit;font-size:15px;background:none}
.entry:hover {color:var(--color-primary)}
.entry span {flex:1;overflow-wrap:anywhere;font-weight:550}
.entry small {display:block;margin-top:4px;font-weight:400}
.entry .el-icon:first-child {background:#227ce9;color:white;border-radius:11px;width:38px;height:38px;font-size:20px;flex-shrink:0}
.entry:nth-of-type(3n+2) .el-icon:first-child {background:#18aa86}
.entry:nth-of-type(3n) .el-icon:first-child {background:#ee961c}
.quiet {padding:20px 0;text-align:center}
@media(max-width:900px){.workspace{grid-template-columns:1fr}.workspace .spotlight{padding:24px}.orb{display:none}.spotlight::before{opacity:.5}.spotlight h2{font-size:21px}}
</style>
