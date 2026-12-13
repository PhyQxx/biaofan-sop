<template>
  <div class="shell" :class="{ console: inAdmin }">
    <header class="mast">
      <router-link class="brand" :to="inAdmin ? '/admin/platform' : '/'">
        <img src="/sail.svg" alt="" width="34" height="34">标帆 SOP
      </router-link>
      <nav v-if="!inAdmin" class="dock" aria-label="工作区">
        <router-link v-for="item in core" :key="item.path" :to="item.path" :class="{ selected: active(item.path) }">
          <el-icon><component :is="item.icon"/></el-icon>{{ item.name }}
        </router-link>
        <el-dropdown v-for="group in groups" :key="group.name" trigger="click">
          <button :class="{ selected: group.entries.some(item => active(item.path)) }">
            <el-icon><component :is="group.icon"/></el-icon>{{ group.name }}
          </button>
          <template #dropdown><el-dropdown-menu>
            <el-dropdown-item v-for="item in group.entries" :key="item.path" @click="router.push(item.path)">
              {{ item.name }}
            </el-dropdown-item>
          </el-dropdown-menu></template>
        </el-dropdown>
      </nav>
      <nav v-else class="admin-menu" aria-label="管理后台">
        <strong>平台管理</strong>
        <router-link v-for="item in admins" :key="item.path" :to="item.path" :class="{selected: active(item.path)}">
          <el-icon><component :is="item.icon"/></el-icon>{{ item.name }}
        </router-link>
      </nav>
      <div class="tools">
        <router-link v-if="inAdmin" to="/">← 返回前台</router-link>
        <el-dropdown v-else trigger="click">
          <button class="space"><span>{{ currentOrg?.name || '个人空间' }}</span>⌄</button>
          <template #dropdown><el-dropdown-menu>
            <el-dropdown-item @click="switchSpace(null)">个人空间</el-dropdown-item>
            <el-dropdown-item v-for="org in authStore.userOrganizations" :key="org.id" @click="switchSpace(org.id)">{{ org.name }}</el-dropdown-item>
            <el-dropdown-item divided @click="router.push('/org/join')">加入或创建组织</el-dropdown-item>
          </el-dropdown-menu></template>
        </el-dropdown>
        <button aria-label="搜索页面" title="搜索页面 ⌘ K" @click="openCmdPalette"><el-icon><Search/></el-icon></button>
        <router-link v-if="!inAdmin" to="/notification" aria-label="通知中心">
          <el-badge :value="unreadNotif" :max="99" :hidden="!unreadNotif"><el-icon><Bell/></el-icon></el-badge>
        </router-link>
        <el-dropdown trigger="click">
          <button class="avatar" aria-label="账户菜单">{{ userInitial }}</button>
          <template #dropdown><el-dropdown-menu>
            <el-dropdown-item @click="router.push('/profile')">{{ user?.username }} · 个人中心</el-dropdown-item>
            <el-dropdown-item v-if="isAdmin && !inAdmin" @click="router.push('/admin/platform')">管理后台</el-dropdown-item>
            <el-dropdown-item @click="toggleTheme">{{ isDark ? '浅色模式' : '深色模式' }}</el-dropdown-item>
            <el-dropdown-item divided @click="handleLogout">退出登录</el-dropdown-item>
          </el-dropdown-menu></template>
        </el-dropdown>
      </div>
    </header>
    <main class="page-container">
      <router-view :key="currentOrgId ?? 'personal'" />
    </main>
    <el-dialog v-model="showCmdPalette" title="快速前往" width="min(500px, 92vw)" @opened="cmdInputRef?.focus()">
      <input ref="cmdInputRef" v-model="cmdQuery" class="lookup" placeholder="搜索页面或操作" @keydown.enter="filteredCommands[0] && runCommand(filteredCommands[0])">
      <div class="matches">
        <button v-for="item in filteredCommands" :key="item.label" @click="runCommand(item)">{{ item.label }}<small>{{ item.hint }}</small></button>
        <p v-if="!filteredCommands.length">没有匹配的页面</p>
      </div>
    </el-dialog>
    <OrgKnowledgeAssistant v-if="!inAdmin && user && currentOrgId" :key="currentOrgId"/>
  </div>
</template>

<script setup lang="ts">
import { Bell, Search, House, Tickets, Reading, Collection, Trophy, User, Setting, Medal, Shop, Grid, Message, Monitor, DataLine, Checked, List } from '@element-plus/icons-vue'
import { getOrgMembers } from '@/api/org'
import { ref, computed, onMounted, onUnmounted, watch, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElNotification } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notification'
import OrgKnowledgeAssistant from '@/components/ai/OrgKnowledgeAssistant.vue'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const notifStore = useNotificationStore()

// 主题管理
const isDark = ref(localStorage.getItem('bf_theme') === 'dark')

function applyTheme(dark: boolean) {
  if (dark) document.documentElement.classList.add('dark-mode')
  else document.documentElement.classList.remove('dark-mode')
}

function toggleTheme() {
  isDark.value = !isDark.value
  localStorage.setItem('bf_theme', isDark.value ? 'dark' : 'light')
  applyTheme(isDark.value)
}


const user = computed(() => authStore.userInfo)
const currentOrgId = computed(() => authStore.currentOrgId)
const currentOrg = computed(() => authStore.currentOrg)
const inAdmin = computed(() => route.path.startsWith('/admin/'))
const manager = ref(false)
watch(currentOrgId, async (id, _, invalidate) => {
  manager.value = false
  if (!id) return
  let stale = false
  invalidate(() => { stale = true })
  const response = await getOrgMembers(id).catch(() => null)
  if (!stale && response?.code === 200) {
    manager.value = response.data.some(m => m.userId === user.value?.id && ['owner', 'admin'].includes(m.role))
  }
}, { immediate: true })

const core = [
  { path: '/', name: '工作台', icon: House },
  { path: '/execution', name: '执行台', icon: Tickets },
  { path: '/sops', name: 'SOP 库', icon: Reading },
  { path: '/stats', name: '统计', icon: DataLine },
]
const admins = [
  { path: '/admin/platform', name: '平台数据', icon: Monitor },
  { path: '/admin/users', name: '用户管理', icon: User },
  { path: '/admin/marketplace', name: '模板审核', icon: Checked },
  { path: '/admin/marketplace/categories', name: '市场分类', icon: Grid },
  { path: '/admin/badges', name: '徽章管理', icon: Medal },
  { path: '/admin/products', name: '商品管理', icon: Shop },
  { path: '/admin/rules', name: '规则管理', icon: List },
  { path: '/admin/ai-config', name: 'AI 配置', icon: Setting },
  { path: '/admin/email-config', name: '邮件配置', icon: Message },
]
const canManage = computed(() => manager.value || (!!user.value && currentOrg.value?.ownerId === user.value.id))
const groups = computed(() => [
  { name: '团队', icon: Collection, entries: [
    ...(currentOrgId.value ? [
      ...(canManage.value ? [
        {path: '/org/team', name: '团队看板'},
        {path: '/org/approvals', name: '审核中心'},
        {path: '/org/dispatch', name: '派发管理'},
      ] : []),
      {path: '/org/manage', name: canManage.value ? '组织管理' : '组织信息'},
    ] : []),
    {path: '/org/exceptions', name: '异常处理'},
    {path: '/org/join', name: '加入或创建组织'},
  ]},
  { name: '生态与激励', icon: Trophy, entries: [
    {path: '/marketplace', name: '模板市场'}, {path: '/user/favorites', name: '我的收藏'},
    {path: '/profile', name: '个人中心'}, {path: '/profile?tab=growth', name: '赛季挑战'},
    {path: '/profile?tab=badges', name: '徽章墙'}, {path: '/profile?tab=store', name: '积分商城'},
    {path: '/leaderboard', name: '排行榜'},
  ]},
])
function active(path: string) {
  return route.path === path || (path === '/sops' && route.path.startsWith('/sop/'))
    || (path === '/marketplace' && route.path.startsWith('/marketplace/'))
}
function switchSpace(id: number | null) {
  if (currentOrgId.value === id) return
  authStore.switchOrg(id)
  router.replace('/')
}
// ---------- ⌘K 命令面板 ----------
const showCmdPalette = ref(false)
const cmdQuery = ref('')
const cmdInputRef = ref<HTMLInputElement | null>(null)

interface CmdItem {
  label: string
  hint: string
  action: () => void
}

const commandItems = computed<CmdItem[]>(() => {

  const links = inAdmin.value ? [...admins, {path:'/', name:'返回前台'}] : [
    ...core, ...groups.value.flatMap(group => group.entries),
    {path:'/sop/new', name:'新建 SOP'}, {path:'/notification', name:'通知中心'},
    ...(isAdmin.value ? [{path:'/admin/platform', name:'管理后台'}] : []),
  ]
  return links.map(item => ({ label:item.name, hint:'前往', action:() => router.push(item.path) }))
})

const filteredCommands = computed(() => {
  const q = cmdQuery.value.trim().toLowerCase()
  if (!q) return commandItems.value
  return commandItems.value.filter((i) => i.label.toLowerCase().includes(q) || i.hint.toLowerCase().includes(q))
})

function openCmdPalette() {
  cmdQuery.value = ''
  showCmdPalette.value = true
  nextTick(() => cmdInputRef.value?.focus())
}

function runCommand(item: CmdItem) {
  showCmdPalette.value = false
  item.action()
}

function onGlobalKeydown(e: KeyboardEvent) {
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault()
    if (showCmdPalette.value) showCmdPalette.value = false
    else openCmdPalette()
  }
}

// ---------- SSE 实时通知（4.5） ----------
const UNREAD_POLL_MS = 60000
let unreadTimer: ReturnType<typeof setInterval> | null = null
let reconnect: ReturnType<typeof setTimeout> | undefined
let notificationSource: EventSource | null = null

function connectNotificationStream() {
  if (notificationSource) return
  const token = localStorage.getItem('bf_token')
  if (!token) return
  try {
    const source = new EventSource(`/api/notifications/stream?token=${encodeURIComponent(token)}`)
    source.addEventListener('ready', () => {
      notifStore.fetchUnreadCount()
    })
    source.addEventListener('notification', (event) => {
      notifStore.fetchUnreadCount()
      try {
        const payload = JSON.parse((event as MessageEvent).data)
        if (payload?.title) {
          ElNotification({ title: payload.title, message: payload.content, type: 'info', duration: 5000 })
        }
      } catch {
        // ignore parse error
      }
    })
    source.onerror = () => {
      source.close()
      notificationSource = null
      reconnect = setTimeout(() => {
        if (authStore.token) connectNotificationStream()
      }, 30000)
    }
    notificationSource = source
  } catch {
    // fallback to polling
  }
}

function disconnectNotificationStream() {
  clearTimeout(reconnect)
  notificationSource?.close()
  notificationSource = null
}

const isAdmin = computed(() => user.value?.role === 'admin')
const userInitial = computed(() => user.value?.username?.charAt(0)?.toUpperCase() || 'U')
const unreadNotif = computed(() => notifStore.unreadCount)

function handleLogout() {
  disconnectNotificationStream()
  authStore.logout()
  router.push('/login')
}

onMounted(() => {
  applyTheme(isDark.value)
  window.addEventListener('keydown', onGlobalKeydown)
  notifStore.fetchUnreadCount()
  unreadTimer = setInterval(() => { notifStore.fetchUnreadCount() }, UNREAD_POLL_MS)
  if (authStore.token) {
    authStore.fetchMyOrgs()
    connectNotificationStream()
  }
})

onUnmounted(() => {
  window.removeEventListener('keydown', onGlobalKeydown)
  if (unreadTimer) clearInterval(unreadTimer)
  disconnectNotificationStream()
})

watch(() => route.path, () => {
  notifStore.fetchUnreadCount()
})
</script>
<style scoped src="./shell.css"></style>
