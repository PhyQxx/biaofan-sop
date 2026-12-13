<template>
  <div class="admin-page">
    <div class="page-header">
      <h2 class="page-title">用户管理 <small>共 {{ total }} 人</small></h2>
      <div class="toolbar">
        <input type="search" aria-label="搜索用户" @search="reload" v-model="keyword" class="search-input" placeholder="搜索手机号或昵称..." @keyup.enter="reload" />
        <button class="btn-secondary" @click="reload">搜索</button>
      </div>
    </div>

    <div class="card">
      <div v-if="loading" class="loading-hint">加载中...</div>
      <div v-else-if="!users.length" class="empty-hint">没有找到用户</div>
      <table v-else class="data-table">
        <thead>
          <tr>
            <th>ID</th>
            <th>昵称</th>
            <th>手机号</th>
            <th>平台角色</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="u in users" :key="u.id">
            <td><code>{{ u.id }}</code></td>
            <td>{{ u.username }}</td>
            <td>{{ u.phone || '-' }}</td>
            <td>
              <span class="role-tag" :class="u.role">{{ u.role === 'admin' ? '管理员' : '用户' }}</span>
            </td>
            <td>
              <span class="status-tag" :class="u.status === 'banned' ? 'banned' : 'active'">
                {{ u.status === 'banned' ? '已封禁' : '正常' }}
              </span>
            </td>
            <td>
              <div class="action-btns" v-if="u.id !== myUserId">
                <button class="btn-xs" @click="toggleRole(u)">{{ u.role === 'admin' ? '降为用户' : '设为管理员' }}</button>
                <button class="btn-xs" @click="toggleBan(u)">{{ u.status === 'banned' ? '解封' : '封禁' }}</button>
                <button class="btn-xs danger" @click="resetPwd(u)">重置密码</button>
              </div>
              <span v-else class="me-hint">当前账号</span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <div class="pager" v-if="total > pageSize">
      <button class="pager-btn" :disabled="page <= 1" @click="page--; loadUsers()">◀ 上一页</button>
      <span>第 {{ page }} 页 · 共 {{ total }} 人</span>
      <button class="pager-btn" :disabled="users.length < pageSize" @click="page++; loadUsers()">下一页 ▶</button>
    </div>
  </div>
</template>

<script setup lang="ts">


/**
 * 平台管理后台：用户管理（4.9）
 * - 搜索、分页、设置平台角色、封禁 / 解封、重置密码
 */
import { ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api'
import { useAuthStore } from '@/stores/auth'

interface UserRow {
  id: number
  username: string
  phone?: string
  role: string
  status: string
}

const authStore = useAuthStore()
const myUserId = computed(() => authStore.userInfo?.id)

const keyword = ref('')
const page = ref(1)
const pageSize = 20
const users = ref<UserRow[]>([])
const total = ref(0)
const loading = ref(false)

function reload() {
  page.value = 1
  loadUsers()
}

async function loadUsers() {
  loading.value = true
  try {
    const res: any = await request.get('/admin/platform/users', {
      params: { page: page.value, size: pageSize, keyword: keyword.value || undefined },
    })
    if (res.code === 200) {
      users.value = res.data.records || []
      total.value = res.data.total || 0
    }
  } finally {
    loading.value = false
  }
}

/** 后端业务失败时 HTTP 仍为 200，按返回码提示 */
function check(res: any, successText: string) {
  if (res.code === 200) {
    ElMessage.success(successText)
    loadUsers()
  } else {
    ElMessage.error(res.message || '操作失败')
  }
}

async function toggleRole(u: UserRow) {
  const target = u.role === 'admin' ? 'user' : 'admin'
  try {
    await ElMessageBox.confirm(`确定把 ${u.username} 的平台角色改为「${target === 'admin' ? '管理员' : '用户'}」吗？`, '确认', { type: 'warning' })
  } catch { return }
  check(await request.put(`/admin/platform/users/${u.id}/role`, { role: target }), '角色已更新')
}

async function toggleBan(u: UserRow) {
  const target = u.status === 'banned' ? 'active' : 'banned'
  const text = target === 'banned'
    ? `确定封禁 ${u.username} 吗？封禁后将无法登录。`
    : `确定解封 ${u.username} 吗？`
  try {
    await ElMessageBox.confirm(text, '确认', { type: 'warning' })
  } catch { return }
  check(await request.put(`/admin/platform/users/${u.id}/status`, { status: target }), target === 'banned' ? '已封禁' : '已解封')
}

async function resetPwd(u: UserRow) {
  let pwd: string
  try {
    const result = await ElMessageBox.prompt(`为 ${u.username} 设置新密码（至少 6 位）`, '重置密码', {
      confirmButtonText: '重置',
      cancelButtonText: '取消',
      inputPlaceholder: '输入新密码',
      inputPattern: /^.{6,}$/,
      inputErrorMessage: '密码至少 6 位',
    })
    pwd = result.value || ''
  } catch { return }
  check(await request.put(`/admin/platform/users/${u.id}/reset-password`, { newPassword: pwd }), '密码已重置')
}

onMounted(loadUsers)
</script>

<style scoped>
.admin-page { max-width: 920px; margin: 0 auto; }
.page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.page-title { margin: 0; font-size: 26px; font-weight: 700; }
.toolbar { display: flex; gap: 10px; }
.search-input { width: 260px; height: 34px; padding: 0 12px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); font-size: 13px; background: #fff; }
.btn-secondary { height: 34px; padding: 0 16px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); background: var(--color-bg-light-elevated); font-size: 13px; cursor: pointer; }

.card { background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 16px 20px; }
.loading-hint, .empty-hint { padding: 20px 0; text-align: center; color: var(--color-text-muted, #999); font-size: 13px; }
.data-table { width: 100%; border-collapse: collapse; font-size: 13px; }
.data-table th { text-align: left; padding: 8px 10px; color: var(--color-text-muted, #999); font-weight: 600; border-bottom: 1px solid var(--color-border-light); }
.data-table td { padding: 10px; border-bottom: 1px solid var(--color-border-light); }
.role-tag, .status-tag { padding: 2px 10px; border-radius: 12px; font-size: 12px; white-space: nowrap; }
.role-tag.admin { background: #E8F3FF; color: #1890FF; }
.role-tag.user { background: #F0F1F5; color: var(--color-text-secondary); }
.status-tag.active { background: #E9F9EE; color: var(--color-success); }
.status-tag.banned { background: #FFECE8; color: var(--color-error); }
.action-btns { display: flex; gap: 6px; }
.btn-xs { height: 26px; padding: 0 10px; border: 1px solid var(--color-border-light); border-radius: var(--radius-sm); background: #fff; font-size: 12px; cursor: pointer; white-space: nowrap; }
.btn-xs.danger { color: var(--color-error); border-color: var(--color-error); }
.me-hint { font-size: 12px; color: var(--color-text-muted, #999); }

.pager { display: flex; justify-content: center; align-items: center; gap: 14px; margin-top: 16px; font-size: 13px; color: var(--color-text-secondary); }
.pager-btn { height: 30px; padding: 0 14px; border: 1px solid var(--color-border-light); border-radius: var(--radius-sm); background: #fff; font-size: 13px; cursor: pointer; }
.pager-btn:disabled { opacity: 0.5; cursor: default; }
</style>
