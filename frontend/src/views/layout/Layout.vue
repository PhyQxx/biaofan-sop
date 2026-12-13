<template>
  <div class="app-shell" :class="{ 'dark-mode': isDark }">
    <!-- Left Navigation Rail -->
    <aside class="sidebar" :class="{ collapsed: sidebarCollapsed }">
      <div class="sidebar-brand">
        <div class="brand-left" @click="router.push('/')">
          <div class="brand-logo">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">
              <path d="M12 2L2 7l10 5 10-5-10-5z" />
              <path d="M2 17l10 5 10-5" />
              <path d="M2 12l10 5 10-5" />
            </svg>
          </div>
          <span class="brand-name" v-show="!sidebarCollapsed">标帆 SOP</span>
        </div>
        <button class="collapse-btn" @click="toggleSidebar" :title="sidebarCollapsed ? '展开侧边栏' : '收起侧边栏'">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <rect x="3" y="3" width="18" height="18" rx="2" />
            <path d="M9 3v18" />
          </svg>
        </button>
      </div>

      <!-- Space Switcher -->
      <div class="space-switcher-wrap" v-if="user">
        <button class="space-btn" @click="showSpaceMenu = !showSpaceMenu" :title="currentOrg ? currentOrg.name : '个人私有空间'">
          <div class="space-btn-left">
            <div class="space-avatar" :class="currentOrg ? 'org' : 'personal'">
              {{ currentOrg ? currentOrg.name.charAt(0) : '私' }}
            </div>
            <div class="space-meta" v-show="!sidebarCollapsed">
              <div class="space-name">{{ currentOrg ? currentOrg.name : '个人私有空间' }}</div>
              <div class="space-role">{{ currentOrg ? '组织协同空间' : '个人私有 · 隔离' }}</div>
            </div>
          </div>
          <svg v-show="!sidebarCollapsed" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <path d="m7 15 5 5 5-5" />
            <path d="m7 9 5-5 5 5" />
          </svg>
        </button>

        <div class="space-dropdown" v-if="showSpaceMenu" @mouseleave="showSpaceMenu = false">
          <div class="dropdown-label">切换工作空间</div>
          <div class="dropdown-item" :class="{ active: !currentOrgId }" @click="handleSwitchOrg(null)">
            <span>个人私有空间</span>
            <span class="space-tag">私有</span>
          </div>
          <div class="dropdown-divider" v-if="userOrganizations.length > 0"></div>
          <div
            v-for="org in userOrganizations"
            :key="org.id"
            class="dropdown-item"
            :class="{ active: currentOrgId === org.id }"
            @click="handleSwitchOrg(org.id)"
          >
            <span>{{ org.name }}</span>
            <span class="space-tag org">组织</span>
          </div>
          <div class="dropdown-divider"></div>
          <div class="dropdown-item join-item" @click="router.push('/org/join'); showSpaceMenu = false">
            <span>+ 加入 / 创建组织</span>
          </div>
        </div>
      </div>

      <!-- Sidebar Navigation -->
      <nav class="sidebar-nav">
        <div class="nav-group">
          <div class="nav-group-title" v-show="!sidebarCollapsed">核心工作区</div>
          <div class="nav-item" :class="{ active: isActive('/') }" @click="router.push('/')" title="工作台">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <rect x="3" y="3" width="7" height="9" rx="1" />
                <rect x="14" y="3" width="7" height="5" rx="1" />
                <rect x="14" y="12" width="7" height="9" rx="1" />
                <rect x="3" y="16" width="7" height="5" rx="1" />
              </svg>
              <span v-show="!sidebarCollapsed">工作台</span>
            </div>
          </div>

          <div class="nav-item" :class="{ active: isActive('/execution') }" @click="router.push('/execution')" title="执行台">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <polygon points="6 3 20 12 6 21 6 3" />
              </svg>
              <span v-show="!sidebarCollapsed">执行台</span>
            </div>
          </div>

          <div class="nav-item" :class="{ active: isActive('/sops') }" @click="router.push('/sops')" title="SOP 库">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H20v20H6.5a2.5 2.5 0 0 1 0-5H20" />
              </svg>
              <span v-show="!sidebarCollapsed">SOP 库</span>
            </div>
          </div>

          <div class="nav-item" :class="{ active: isActive('/stats') }" @click="router.push('/stats')" title="数据统计">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="M3 3v18h18" />
                <path d="m19 9-5 5-4-4-3 3" />
              </svg>
              <span v-show="!sidebarCollapsed">数据统计</span>
            </div>
          </div>
        </div>

        <div class="nav-group">
          <div class="nav-group-title" v-show="!sidebarCollapsed">协同与治理</div>
          <div class="nav-item" v-if="currentOrgId" :class="{ active: isActive('/org/team') }" @click="router.push('/org/team')" title="团队看板">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
                <circle cx="9" cy="7" r="4" />
                <path d="M22 21v-2a4 4 0 0 0-3-3.87" />
                <path d="M16 3.13a4 4 0 0 1 0 7.75" />
              </svg>
              <span v-show="!sidebarCollapsed">团队看板</span>
            </div>
          </div>

          <div class="nav-item" v-if="currentOrgId" :class="{ active: isActive('/org/approvals') }" @click="router.push('/org/approvals')" title="审核中心">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="M9 11l3 3L22 4" />
                <path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11" />
              </svg>
              <span v-show="!sidebarCollapsed">审核中心</span>
            </div>
          </div>

          <div class="nav-item" v-if="currentOrgId" :class="{ active: isActive('/org/dispatch') }" @click="router.push('/org/dispatch')" title="派发管理">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="m22 2-7 20-4-9-9-4Z" />
                <path d="M22 2 11 13" />
              </svg>
              <span v-show="!sidebarCollapsed">派发管理</span>
            </div>
          </div>

          <div class="nav-item" :class="{ active: isActive('/org/exceptions') }" @click="router.push('/org/exceptions')" title="异常处理">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3Z" />
                <path d="M12 9v4" />
                <path d="M12 17h.01" />
              </svg>
              <span v-show="!sidebarCollapsed">异常处理</span>
            </div>
          </div>

          <div class="nav-item" v-if="currentOrgId" :class="{ active: isActive('/org/manage') }" @click="router.push('/org/manage')" title="组织管理">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="M6 22V4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v18Z" />
                <path d="M6 12H4a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2h2" />
                <path d="M18 9h2a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-2" />
              </svg>
              <span v-show="!sidebarCollapsed">组织管理</span>
            </div>
          </div>
        </div>

        <div class="nav-group">
          <div class="nav-group-title" v-show="!sidebarCollapsed">生态与激励</div>
          <div class="nav-item" :class="{ active: isActive('/marketplace') }" @click="router.push('/marketplace')" title="模板市场">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <circle cx="8" cy="21" r="1" />
                <circle cx="19" cy="21" r="1" />
                <path d="M2.05 2.05h2l2.66 12.42a2 2 0 0 0 2 1.58h9.78a2 2 0 0 0 1.95-1.57l1.65-7.43H5.12" />
              </svg>
              <span v-show="!sidebarCollapsed">模板市场</span>
            </div>
          </div>

          <div class="nav-item" :class="{ active: isActive('/user/favorites') }" @click="router.push('/user/favorites')" title="我的收藏">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2" />
              </svg>
              <span v-show="!sidebarCollapsed">我的收藏</span>
            </div>
          </div>

          <div class="nav-item" :class="{ active: isActive('/profile') }" @click="router.push('/profile')" title="个人中心">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2" />
                <circle cx="12" cy="7" r="4" />
              </svg>
              <span v-show="!sidebarCollapsed">个人中心</span>
            </div>
          </div>

          <div class="nav-item" :class="{ active: isActive('/leaderboard') }" @click="router.push('/leaderboard')" title="排行榜">
            <div class="nav-item-left">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="M6 9H4.5a2.5 2.5 0 0 1 0-5H6" />
                <path d="M18 9h1.5a2.5 2.5 0 0 0 0-5H18" />
                <path d="M4 22h16" />
                <path d="M18 2H6v7a6 6 0 0 0 12 0V2Z" />
              </svg>
              <span v-show="!sidebarCollapsed">排行榜</span>
            </div>
          </div>
        </div>

        <!-- Admin Section -->
        <div class="nav-group" v-if="isAdmin">
          <div class="nav-group-title clickable" v-show="!sidebarCollapsed" @click="adminExpanded = !adminExpanded">
            <span>管理后台</span>
            <span>{{ adminExpanded ? '▾' : '▸' }}</span>
          </div>
          <template v-if="adminExpanded || sidebarCollapsed">
            <div class="nav-item" :class="{ active: isActive('/admin/platform') }" @click="router.push('/admin/platform')" title="平台数据">
              <div class="nav-item-left">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 20V10" /><path d="M18 20V4" /><path d="M6 20v-4" /></svg>
                <span v-show="!sidebarCollapsed">平台数据</span>
              </div>
            </div>
            <div class="nav-item" :class="{ active: isActive('/admin/users') }" @click="router.push('/admin/users')" title="用户管理">
              <div class="nav-item-left">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" /><circle cx="9" cy="7" r="4" /></svg>
                <span v-show="!sidebarCollapsed">用户管理</span>
              </div>
            </div>
            <div class="nav-item" :class="{ active: isActive('/admin/ai-config') }" @click="router.push('/admin/ai-config')" title="AI 配置">
              <div class="nav-item-left">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="m12 3-1.912 5.813a2 2 0 0 1-1.275 1.275L3 12l5.813 1.912a2 2 0 0 1 1.275 1.275L12 21l1.912-5.813a2 2 0 0 1 1.275-1.275L21 12l-5.813-1.912a2 2 0 0 1-1.275-1.275L12 3Z" /></svg>
                <span v-show="!sidebarCollapsed">AI 配置</span>
              </div>
            </div>
            <div class="nav-item" :class="{ active: isActive('/admin/email-config') }" @click="router.push('/admin/email-config')" title="邮件配置">
              <div class="nav-item-left">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect width="20" height="16" x="2" y="4" rx="2" /><path d="m22 7-8.97 5.7a1.94 1.94 0 0 1-2.06 0L2 7" /></svg>
                <span v-show="!sidebarCollapsed">邮件配置</span>
              </div>
            </div>
            <div class="nav-item" :class="{ active: isActive('/admin/marketplace') }" @click="router.push('/admin/marketplace')" title="市场审核">
              <div class="nav-item-left">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10" /></svg>
                <span v-show="!sidebarCollapsed">市场审核</span>
              </div>
            </div>
            <div class="nav-item" :class="{ active: isActive('/admin/badges') }" @click="router.push('/admin/badges')" title="徽章管理">
              <div class="nav-item-left">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="8" r="6" /><path d="M15.477 12.89 17 22l-5-3-5 3 1.523-9.11" /></svg>
                <span v-show="!sidebarCollapsed">徽章管理</span>
              </div>
            </div>
            <div class="nav-item" :class="{ active: isActive('/admin/products') }" @click="router.push('/admin/products')" title="商品管理">
              <div class="nav-item-left">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="m7.5 4.27 9 5.15" /><path d="M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16Z" /></svg>
                <span v-show="!sidebarCollapsed">商品管理</span>
              </div>
            </div>
            <div class="nav-item" :class="{ active: isActive('/admin/rules') }" @click="router.push('/admin/rules')" title="规则管理">
              <div class="nav-item-left">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" /><path d="M14 2v6h6" /></svg>
                <span v-show="!sidebarCollapsed">规则管理</span>
              </div>
            </div>
          </template>
        </div>
      </nav>

      <!-- Sidebar Footer -->
      <div class="sidebar-footer">
        <div class="user-pill" @click="showUserMenu = !showUserMenu">
          <div class="avatar-circle">{{ userInitial }}</div>
          <div class="user-meta" v-show="!sidebarCollapsed">
            <div class="user-name">{{ user?.username || '用户' }}</div>
            <div class="user-sub">{{ isAdmin ? '系统管理员' : '标准成员' }}</div>
          </div>
        </div>
        <div class="user-menu-pop" v-if="showUserMenu" @mouseleave="showUserMenu = false">
          <div class="dropdown-item" @click="showUserMenu = false; router.push('/profile')">个人中心</div>
          <div class="dropdown-divider"></div>
          <div class="dropdown-item danger" @click="showUserMenu = false; handleLogout()">退出登录</div>
        </div>
      </div>
    </aside>

    <!-- Main Workspace -->
    <div class="main-area" :class="{ expanded: sidebarCollapsed }">
      <header class="topbar">
        <div class="topbar-left">
          <div class="breadcrumb">
            <span class="crumb-space">{{ currentOrg ? currentOrg.name : '个人私有空间' }}</span>
            <span class="crumb-sep">/</span>
            <strong class="crumb-page">{{ currentPageTitle }}</strong>
          </div>
        </div>

        <button class="cmd-trigger" @click="openCmdPalette">
          <span class="cmd-left">
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <circle cx="11" cy="11" r="8" />
              <path d="m21 21-4.3-4.3" />
            </svg>
            <span>快速跳转页面或命令...</span>
          </span>
          <span class="cmd-kbd">⌘K</span>
        </button>

        <div class="topbar-right">
          <button class="btn-new" @click="router.push('/sop/new')" aria-label="新建 SOP">
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4">
              <path d="M5 12h14" />
              <path d="M12 5v14" />
            </svg>
            <span>新建 SOP</span>
          </button>

          <button class="icon-btn" @click="router.push('/notification')" aria-label="查看通知" title="通知中心">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9" />
              <path d="M10.3 21a1.94 1.94 0 0 0 3.4 0" />
            </svg>
            <span class="notif-badge" v-if="unreadNotif > 0">{{ unreadNotif > 9 ? '9+' : unreadNotif }}</span>
          </button>

          <button class="icon-btn" @click="toggleTheme" :title="isDark ? '切换到明亮模式' : '切换到暗黑模式'">
            <svg v-if="isDark" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <circle cx="12" cy="12" r="4" />
              <path d="M12 2v2" /><path d="M12 20v2" /><path d="m4.93 4.93 1.41 1.41" />
              <path d="m17.66 17.66 1.41 1.41" /><path d="M2 12h2" /><path d="M20 12h2" />
              <path d="m6.34 17.66-1.41 1.41" /><path d="m19.07 4.93-1.41 1.41" />
            </svg>
            <svg v-else width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z" />
            </svg>
          </button>
        </div>
      </header>

      <main class="layout-main">
        <div class="page-container">
          <RouterView />
        </div>
      </main>
    </div>

    <!-- Command Palette Modal (⌘K) -->
    <div class="cmd-backdrop" v-if="showCmdPalette" @click.self="showCmdPalette = false">
      <div class="cmd-box">
        <div class="cmd-input-row">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <circle cx="11" cy="11" r="8" />
            <path d="m21 21-4.3-4.3" />
          </svg>
          <input
            ref="cmdInputRef"
            v-model="cmdQuery"
            placeholder="输入页面名称或快捷操作..."
            @keydown.esc="showCmdPalette = false"
          />
          <span class="cmd-kbd">ESC</span>
        </div>
        <div class="cmd-list">
          <div
            v-for="item in filteredCommands"
            :key="item.label"
            class="cmd-item"
            @click="runCommand(item)"
          >
            <span>{{ item.label }}</span>
            <span class="cmd-hint">{{ item.hint }}</span>
          </div>
          <div v-if="filteredCommands.length === 0" class="cmd-empty">未找到匹配指令</div>
        </div>
      </div>
    </div>

    <!-- AI Knowledge Assistant: Only visible in Org Space -->
    <OrgKnowledgeAssistant v-if="user && currentOrgId" />
  </div>
</template>

<script setup lang="ts">
/**
 * PC 端主布局组件 - 现代企业级可折叠左侧导航 + 顶部毛玻璃导航栏 + 全局 ⌘K 命令面板
 */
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

const showUserMenu = ref(false)
const showSpaceMenu = ref(false)
const sidebarCollapsed = ref(localStorage.getItem('bf_sidebar_collapsed') === '1')
const adminExpanded = ref(route.path.startsWith('/admin'))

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

function toggleSidebar() {
  sidebarCollapsed.value = !sidebarCollapsed.value
  localStorage.setItem('bf_sidebar_collapsed', sidebarCollapsed.value ? '1' : '0')
}

const user = computed(() => authStore.userInfo)
const userOrganizations = computed(() => authStore.userOrganizations)
const currentOrgId = computed(() => authStore.currentOrgId)
const currentOrg = computed(() => authStore.currentOrg)

const PAGE_TITLES: Record<string, string> = {
  '/': '工作台',
  '/execution': '执行台',
  '/sops': 'SOP 库',
  '/stats': '数据统计',
  '/notification': '通知中心',
  '/profile': '个人中心',
  '/leaderboard': '排行榜',
  '/user/favorites': '我的收藏',
  '/marketplace': '模板市场',
  '/org/team': '团队看板',
  '/org/approvals': '审核中心',
  '/org/dispatch': '派发管理',
  '/org/exceptions': '异常处理',
  '/org/manage': '组织管理',
  '/org/join': '加入 / 创建组织',
  '/sop/new': '新建 SOP',
}

const currentPageTitle = computed(() => {
  if (PAGE_TITLES[route.path]) return PAGE_TITLES[route.path]
  if (route.path.includes('/edit')) return 'SOP 编辑器'
  if (route.path.includes('/versions')) return '版本历史'
  if (route.path.startsWith('/marketplace/')) return '模板详情'
  if (route.path.startsWith('/admin/')) return '管理后台'
  return '标帆 SOP'
})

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
  const list: CmdItem[] = [
    { label: '前往 工作台', hint: '页面', action: () => router.push('/') },
    { label: '前往 执行台', hint: '页面', action: () => router.push('/execution') },
    { label: '前往 SOP 库', hint: '页面', action: () => router.push('/sops') },
    { label: '新建 SOP 流程', hint: '操作', action: () => router.push('/sop/new') },
    { label: '前往 模板市场', hint: '页面', action: () => router.push('/marketplace') },
    { label: '前往 数据统计', hint: '页面', action: () => router.push('/stats') },
    { label: '前往 个人中心与徽章', hint: '页面', action: () => router.push('/profile') },
    { label: '切换明亮 / 暗黑主题', hint: '设置', action: () => toggleTheme() },
  ]
  if (currentOrgId.value) {
    list.push(
      { label: '前往 团队看板', hint: '组织', action: () => router.push('/org/team') },
      { label: '前往 审核中心', hint: '组织', action: () => router.push('/org/approvals') },
      { label: '前往 派发管理', hint: '组织', action: () => router.push('/org/dispatch') },
    )
  }
  return list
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
      setTimeout(() => {
        if (authStore.token) connectNotificationStream()
      }, 30000)
    }
    notificationSource = source
  } catch {
    // fallback to polling
  }
}

function disconnectNotificationStream() {
  notificationSource?.close()
  notificationSource = null
}

const isAdmin = computed(() => user.value?.role === 'admin')
const userInitial = computed(() => user.value?.username?.charAt(0)?.toUpperCase() || 'U')
const unreadNotif = computed(() => notifStore.unreadCount)

function isActive(path: string) {
  if (path === '/') return route.path === '/'
  return route.path.startsWith(path)
}

function handleLogout() {
  disconnectNotificationStream()
  authStore.logout()
  router.push('/login')
}

function handleSwitchOrg(id: number | null) {
  authStore.switchOrg(id)
  showSpaceMenu.value = false
  router.replace({ path: route.path, query: { ...route.query, _t: Date.now() } })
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

<style scoped>
.app-shell {
  display: flex;
  min-height: 100vh;
  background: var(--color-bg-base);
  color: var(--color-text-primary);
}

/* Sidebar */
.sidebar {
  width: 244px;
  background: var(--color-bg-elevated);
  border-right: 1px solid var(--color-border);
  display: flex;
  flex-direction: column;
  position: fixed;
  top: 0;
  left: 0;
  bottom: 0;
  z-index: 40;
  transition: width 0.2s ease;
}
.sidebar.collapsed { width: 68px; }

.sidebar-brand {
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 14px;
  border-bottom: 1px solid var(--color-border);
}
.brand-left {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  user-select: none;
}
.brand-logo {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: linear-gradient(135deg, #4F46E5, #7C3AED);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2px 8px rgba(79, 70, 229, 0.28);
  flex-shrink: 0;
}
.brand-name {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--color-text-primary);
}
.collapse-btn {
  width: 28px;
  height: 28px;
  border-radius: 6px;
  border: none;
  background: transparent;
  color: var(--color-text-muted);
  display: flex;
  align-items: center;
  justify-content: center;
}
.collapse-btn:hover { background: var(--color-bg-hover); color: var(--color-text-primary); }

/* Space Switcher */
.space-switcher-wrap { padding: 12px 12px 6px; position: relative; }
.space-btn {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  transition: border-color 0.15s;
}
.sidebar.collapsed .space-btn { justify-content: center; padding: 8px; }
.space-btn:hover { border-color: var(--color-primary-border); }
.space-btn-left { display: flex; align-items: center; gap: 9px; min-width: 0; }
.space-avatar {
  width: 26px;
  height: 26px;
  border-radius: 7px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: #fff;
  flex-shrink: 0;
}
.space-avatar.org { background: linear-gradient(135deg, #0EA5E9, #2563EB); }
.space-avatar.personal { background: linear-gradient(135deg, #8B5CF6, #4F46E5); }
.space-meta { text-align: left; min-width: 0; }
.space-name { font-size: 13px; font-weight: 600; color: var(--color-text-primary); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; max-width: 132px; }
.space-role { font-size: 11px; color: var(--color-text-muted); }

.space-dropdown {
  position: absolute;
  top: 58px;
  left: 12px;
  min-width: 220px;
  background: var(--color-bg-elevated);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lg);
  padding: 6px;
  z-index: 80;
}
.dropdown-label {
  padding: 6px 10px 4px;
  font-size: 11px;
  font-weight: 600;
  color: var(--color-text-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}
.dropdown-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-radius: 7px;
  font-size: 13px;
  color: var(--color-text-primary);
  cursor: pointer;
}
.dropdown-item:hover { background: var(--color-bg-hover); }
.dropdown-item.active { background: var(--color-primary-subtle); color: var(--color-primary); font-weight: 600; }
.dropdown-item.danger { color: var(--color-error); }
.dropdown-divider { height: 1px; background: var(--color-border); margin: 4px 0; }
.space-tag { font-size: 11px; padding: 1px 7px; border-radius: 99px; background: var(--color-bg-surface); color: var(--color-text-secondary); }
.space-tag.org { background: var(--color-primary-subtle); color: var(--color-primary); }
.join-item { color: var(--color-primary); font-weight: 500; }

/* Navigation */
.sidebar-nav { flex: 1; overflow-y: auto; padding: 6px 12px 16px; }
.nav-group { margin-bottom: 12px; }
.nav-group-title {
  padding: 6px 10px 4px;
  font-size: 11px;
  font-weight: 600;
  color: var(--color-text-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.nav-group-title.clickable { cursor: pointer; }
.nav-group-title.clickable:hover { color: var(--color-text-secondary); }

.nav-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-radius: 8px;
  font-size: 13.5px;
  font-weight: 500;
  color: var(--color-text-secondary);
  cursor: pointer;
  margin-bottom: 2px;
  transition: all 0.15s;
}
.sidebar.collapsed .nav-item { justify-content: center; padding: 10px; }
.nav-item-left { display: flex; align-items: center; gap: 10px; min-width: 0; }
.nav-item:hover { background: var(--color-bg-hover); color: var(--color-text-primary); }
.nav-item.active {
  background: var(--color-primary-subtle);
  color: var(--color-primary);
  font-weight: 600;
}

/* Sidebar Footer */
.sidebar-footer {
  padding: 10px 12px;
  border-top: 1px solid var(--color-border);
  position: relative;
}
.user-pill {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 8px;
  border-radius: 8px;
  cursor: pointer;
}
.sidebar.collapsed .user-pill { justify-content: center; padding: 6px; }
.user-pill:hover { background: var(--color-bg-hover); }
.avatar-circle {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: linear-gradient(135deg, #4F46E5, #EC4899);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  flex-shrink: 0;
}
.user-meta { min-width: 0; }
.user-name { font-size: 13px; font-weight: 600; color: var(--color-text-primary); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.user-sub { font-size: 11px; color: var(--color-text-muted); }

.user-menu-pop {
  position: absolute;
  bottom: 62px;
  left: 12px;
  right: 12px;
  min-width: 150px;
  background: var(--color-bg-elevated);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lg);
  padding: 6px;
  z-index: 80;
}

/* Main Area */
.main-area {
  flex: 1;
  margin-left: 244px;
  display: flex;
  flex-direction: column;
  min-width: 0;
  transition: margin-left 0.2s ease;
}
.main-area.expanded { margin-left: 68px; }

/* Topbar */
.topbar {
  height: 56px;
  background: var(--color-bg-elevated);
  border-bottom: 1px solid var(--color-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
  position: sticky;
  top: 0;
  z-index: 30;
}
.topbar-left { display: flex; align-items: center; gap: 12px; }
.breadcrumb { display: flex; align-items: center; gap: 6px; font-size: 13px; color: var(--color-text-muted); }
.crumb-page { color: var(--color-text-primary); font-weight: 600; }

.cmd-trigger {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 280px;
  height: 34px;
  padding: 0 12px;
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  color: var(--color-text-muted);
  font-size: 13px;
  transition: border-color 0.15s;
}
.cmd-trigger:hover { border-color: var(--color-border-hover); color: var(--color-text-secondary); }
.cmd-left { display: flex; align-items: center; gap: 8px; }
.cmd-kbd {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--color-bg-elevated);
  border: 1px solid var(--color-border);
  color: var(--color-text-muted);
  font-family: monospace;
}

.topbar-right { display: flex; align-items: center; gap: 10px; }
.btn-new {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 14px;
  background: var(--color-primary);
  color: #fff;
  border: none;
  border-radius: 8px;
  font-size: 13px;
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(79, 70, 229, 0.25);
  transition: background 0.15s;
}
.btn-new:hover { background: var(--color-primary-hover); }

.icon-btn {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  border: none;
  background: transparent;
  color: var(--color-text-secondary);
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
  transition: all 0.15s;
}
.icon-btn:hover { background: var(--color-bg-hover); color: var(--color-text-primary); }
.notif-badge {
  position: absolute;
  top: 2px;
  right: 2px;
  background: var(--color-error);
  color: #fff;
  font-size: 10px;
  font-weight: 700;
  min-width: 16px;
  height: 16px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0 3px;
}

/* Main Content */
.layout-main {
  flex: 1;
  padding: 24px 28px 48px;
  min-height: calc(100vh - 56px);
}
.page-container {
  max-width: 1360px;
  margin: 0 auto;
}

/* Command Palette */
.cmd-backdrop {
  position: fixed;
  inset: 0;
  background: var(--color-bg-overlay);
  backdrop-filter: blur(4px);
  z-index: 200;
  display: flex;
  align-items: flex-start;
  justify-content: center;
  padding-top: 14vh;
}
.cmd-box {
  width: 540px;
  max-width: 92vw;
  background: var(--color-bg-elevated);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lg);
  overflow: hidden;
}
.cmd-input-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 16px;
  border-bottom: 1px solid var(--color-border);
  color: var(--color-text-muted);
}
.cmd-input-row input {
  flex: 1;
  border: none;
  outline: none;
  background: transparent;
  font-size: 15px;
  color: var(--color-text-primary);
}
.cmd-list { max-height: 320px; overflow-y: auto; padding: 8px; }
.cmd-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-radius: 8px;
  font-size: 13.5px;
  cursor: pointer;
  color: var(--color-text-primary);
}
.cmd-item:hover { background: var(--color-primary-subtle); color: var(--color-primary); }
.cmd-hint {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 99px;
  background: var(--color-bg-surface);
  color: var(--color-text-muted);
}
.cmd-empty { padding: 24px; text-align: center; font-size: 13px; color: var(--color-text-muted); }

@media (max-width: 768px) {
  .cmd-trigger { width: auto; }
  .cmd-trigger span:not(.cmd-kbd) { display: none; }
}
</style>
