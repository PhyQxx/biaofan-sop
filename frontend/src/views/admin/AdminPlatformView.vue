<template>
  <div class="admin-page">
    <div class="page-header">
      <h2 class="page-title">平台数据</h2>
      <div class="toolbar">
        <input v-show="panel === 0" v-model="keyword" class="search-input" placeholder="搜索组织名称..." @keyup.enter="reloadOrgs" />
        <button v-show="panel === 0" class="btn-secondary" @click="reloadOrgs">搜索</button>
        <select v-show="panel === 1" v-model="usageDays" class="filter-select" @change="loadAiUsage">
          <option :value="7">AI 用量：近 7 天</option>
          <option :value="30">AI 用量：近 30 天</option>
          <option :value="90">AI 用量：近 90 天</option>
        </select>
      </div>
    </div>

    <nav class="admin-tabs" aria-label="平台数据视图">
      <button v-for="(label,index) in ['组织列表','AI 用量','审计日志']" :key="label" :class="{active: panel === index}" @click="panel = index">{{ label }}</button>
    </nav>
    <!-- 组织列表 -->
    <div v-show="panel === 0" class="card">
      <h3 class="section-title">组织列表（{{ orgTotal }}）</h3>
      <div v-if="loadingOrgs" class="loading-hint">加载中...</div>
      <div v-else-if="!orgs.length" class="empty-hint">暂无组织</div>
      <table v-else class="data-table">
        <thead>
          <tr><th>ID</th><th>名称</th><th>所有者</th><th>成员数</th><th>状态</th><th>创建时间</th><th>操作</th></tr>
        </thead>
        <tbody>
          <tr v-for="o in orgs" :key="o.id">
            <td><code>{{ o.id }}</code></td>
            <td>{{ o.name }}</td>
            <td>{{ o.ownerId }}</td>
            <td>{{ o.memberCount }}</td>
            <td>
              <span class="org-status" :class="o.status === 'disabled' ? 'disabled' : 'active'">
                {{ o.status === 'disabled' ? '已停用' : '正常' }}
              </span>
            </td>
            <td>{{ formatDate(o.createdAt) }}</td>
            <td>
              <button class="btn-xs" :class="{ danger: o.status !== 'disabled' }" @click="toggleOrgStatus(o)">
                {{ o.status === 'disabled' ? '启用' : '停用' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div class="pager" v-if="orgTotal > orgPageSize">
        <button class="pager-btn" :disabled="orgPage <= 1" @click="orgPage--; loadOrgs()">◀</button>
        <span>第 {{ orgPage }} 页</span>
        <button class="pager-btn" :disabled="orgs.length < orgPageSize" @click="orgPage++; loadOrgs()">▶</button>
      </div>
    </div>

    <!-- AI 用量 -->
    <div v-show="panel === 1" class="card">
      <h3 class="section-title">AI 调用用量（近 {{ usageDays }} 天，共 {{ usageTotal }} 次）</h3>
      <div v-if="loadingUsage" class="loading-hint">加载中...</div>
      <div v-else-if="!usageByDay.length" class="empty-hint">暂无调用记录</div>
      <template v-else>
        <h4 class="sub-title">按天</h4>
        <table class="data-table">
          <thead><tr><th>日期</th><th>调用次数</th><th>失败</th></tr></thead>
          <tbody>
            <tr v-for="row in usageByDay" :key="row.day">
              <td>{{ row.day }}</td>
              <td>{{ row.calls }}</td>
              <td :class="{ bad: Number(row.failures) > 0 }">{{ row.failures }}</td>
            </tr>
          </tbody>
        </table>
        <h4 class="sub-title">按用户（Top {{ usageByUser.length }}）</h4>
        <table class="data-table">
          <thead><tr><th>用户</th><th>调用次数</th><th>最近调用</th></tr></thead>
          <tbody>
            <tr v-for="row in usageByUser" :key="row.userId">
              <td>{{ row.username }}</td>
              <td>{{ row.calls }}</td>
              <td>{{ formatDateTime(row.lastCallAt) }}</td>
            </tr>
          </tbody>
        </table>
      </template>
    </div>

    <!-- 审计日志 -->
    <div v-show="panel === 2" class="card">
      <h3 class="section-title">管理员操作审计日志</h3>
      <div v-if="loadingAudit" class="loading-hint">加载中...</div>
      <div v-else-if="!auditLogs.length" class="empty-hint">暂无审计记录</div>
      <table v-else class="data-table">
        <thead>
          <tr><th>时间</th><th>管理员</th><th>操作</th><th>目标</th><th>参数摘要</th><th>IP</th></tr>
        </thead>
        <tbody>
          <tr v-for="log in auditLogs" :key="log.id">
            <td>{{ formatDateTime(log.createdAt) }}</td>
            <td>{{ log.adminName || log.adminId }}</td>
            <td class="action-cell">{{ log.action }}</td>
            <td>{{ log.targetType }}{{ log.targetId ? `#${log.targetId}` : '' }}</td>
            <td class="details-cell">{{ log.details || '-' }}</td>
            <td>{{ log.ip || '-' }}</td>
          </tr>
        </tbody>
      </table>
      <div class="pager" v-if="auditTotal > auditPageSize">
        <button class="pager-btn" :disabled="auditPage <= 1" @click="auditPage--; loadAudit()">◀</button>
        <span>第 {{ auditPage }} 页</span>
        <button class="pager-btn" :disabled="auditLogs.length < auditPageSize" @click="auditPage++; loadAudit()">▶</button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">


/**
 * 平台管理后台：组织列表 / AI 用量统计 / 审计日志（4.9）
 */
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api'

const PAGE_SIZE = 20

// ---- 组织 ----
const panel = ref(0)
const keyword = ref('')
const orgPage = ref(1)
const orgPageSize = PAGE_SIZE
const orgs = ref<any[]>([])
const orgTotal = ref(0)
const loadingOrgs = ref(false)

// ---- AI 用量 ----
const usageDays = ref(30)
const usageByDay = ref<any[]>([])
const usageByUser = ref<any[]>([])
const usageTotal = ref(0)
const loadingUsage = ref(false)

// ---- 审计 ----
const auditPage = ref(1)
const auditPageSize = PAGE_SIZE
const auditLogs = ref<any[]>([])
const auditTotal = ref(0)
const loadingAudit = ref(false)

function reloadOrgs() {
  orgPage.value = 1
  loadOrgs()
}

async function loadOrgs() {
  loadingOrgs.value = true
  try {
    const res: any = await request.get('/admin/platform/organizations', {
      params: { page: orgPage.value, size: orgPageSize, keyword: keyword.value || undefined },
    })
    if (res.code === 200) {
      orgs.value = res.data.records || []
      orgTotal.value = res.data.total || 0
    }
  } finally {
    loadingOrgs.value = false
  }
}

async function toggleOrgStatus(o: any) {
  const target = o.status === 'disabled' ? 'active' : 'disabled'
  const text = target === 'disabled'
    ? `确定停用组织「${o.name}」吗？停用后将拒绝新的加入申请。`
    : `确定启用组织「${o.name}」吗？`
  try {
    await ElMessageBox.confirm(text, '确认', { type: 'warning' })
  } catch { return }
  const res: any = await request.put(`/admin/platform/organizations/${o.id}/status`, { status: target })
  if (res.code === 200) {
    ElMessage.success(target === 'disabled' ? '已停用' : '已启用')
    await loadOrgs()
  } else {
    ElMessage.error(res.message || '操作失败')
  }
}

async function loadAiUsage() {
  loadingUsage.value = true
  try {
    const res: any = await request.get('/admin/platform/ai-usage', { params: { days: usageDays.value } })
    if (res.code === 200) {
      usageByDay.value = res.data.byDay || []
      usageByUser.value = res.data.byUser || []
      usageTotal.value = res.data.totalCalls || 0
    }
  } finally {
    loadingUsage.value = false
  }
}

async function loadAudit() {
  loadingAudit.value = true
  try {
    const res: any = await request.get('/admin/platform/audit-logs', {
      params: { page: auditPage.value, size: auditPageSize },
    })
    if (res.code === 200) {
      auditLogs.value = res.data.records || []
      auditTotal.value = res.data.total || 0
    }
  } finally {
    loadingAudit.value = false
  }
}

const formatDate = (d?: string) => (d ? d.replace('T', ' ').substring(0, 10) : '-')
const formatDateTime = (d?: string) => (d ? d.replace('T', ' ').substring(0, 19) : '-')

onMounted(() => {
  loadOrgs()
  loadAiUsage()
  loadAudit()
})
</script>

<style scoped>
.admin-page { max-width: 960px; margin: 0 auto; }
.page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.page-title { margin: 0; font-size: 26px; font-weight: 700; }
.toolbar { display: flex; gap: 10px; }
.search-input { width: 220px; height: 34px; padding: 0 12px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); font-size: 13px; background: #fff; }
.filter-select { height: 34px; padding: 0 10px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); font-size: 13px; background: #fff; }
.btn-secondary { height: 34px; padding: 0 16px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); background: var(--color-bg-light-elevated); font-size: 13px; cursor: pointer; }

.card { background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 16px 20px; margin-bottom: 16px; }
.section-title { margin: 0 0 12px; font-size: 15px; font-weight: 700; }
.sub-title { margin: 14px 0 8px; font-size: 13px; color: var(--color-text-secondary); }
.loading-hint, .empty-hint { padding: 16px 0; text-align: center; color: var(--color-text-muted, #999); font-size: 13px; }
.data-table { width: 100%; border-collapse: collapse; font-size: 13px; }
.data-table th { text-align: left; padding: 8px 10px; color: var(--color-text-muted, #999); font-weight: 600; border-bottom: 1px solid var(--color-border-light); }
.data-table td { padding: 8px 10px; border-bottom: 1px solid var(--color-border-light); }
.action-cell { font-family: monospace; font-size: 12px; }
.details-cell { max-width: 240px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--color-text-secondary); }
.bad { color: var(--color-error); }
.pager { display: flex; justify-content: center; align-items: center; gap: 14px; margin-top: 12px; font-size: 13px; color: var(--color-text-secondary); }
.pager-btn { height: 30px; padding: 0 14px; border: 1px solid var(--color-border-light); border-radius: var(--radius-sm); background: #fff; font-size: 13px; cursor: pointer; }
.pager-btn:disabled { opacity: 0.5; cursor: default; }
</style>
