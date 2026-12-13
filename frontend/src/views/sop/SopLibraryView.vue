<template>
  <div class="sop-library-page">
    <div class="page-header">
      <div>
        <h1 class="page-title">SOP 库</h1>
        <p class="page-desc">{{ scopeLabel }} · 共 {{ total }} 个 SOP</p>
      </div>
      <div class="header-actions">
        <label class="import-label">
          <input type="file" accept=".xlsx,.xls" ref="importInput" @change="handleImport" hidden />
          <button class="btn-secondary" :disabled="importing" @click="importInput?.click()">
            {{ importing ? '导入中...' : '导入 Excel' }}
          </button>
        </label>
        <button class="btn-secondary" @click="downloadTemplate">下载模板</button>
        <button class="btn-secondary" @click="openRecycleBin">回收站</button>
        <button class="btn-primary" @click="router.push('/sop/new')">+ 新建 SOP</button>
      </div>
    </div>

    <!-- 搜索与筛选 -->
    <div class="toolbar">
      <input
        v-model="keyword" type="search" aria-label="搜索 SOP" @search="reload"
        class="search-input"
        placeholder="搜索 SOP 标题或描述..."
        @keyup.enter="reload"
      />
      <select v-model="category" class="filter-select" @change="reload">
        <option value="">全部分类</option>
        <option value="安全">安全</option>
        <option value="卫生">卫生</option>
        <option value="设备">设备</option>
        <option value="服务">服务</option>
        <option value="培训">培训</option>
        <option value="其他">其他</option>
      </select>
      <select v-model="status" class="filter-select" @change="reload">
        <option value="">全部状态</option>
        <option value="published">已发布</option>
        <option value="draft">草稿</option>
        <option value="pending_review">审核中</option>
        <option value="rejected">已驳回</option>
      </select>

      <button class="btn-secondary" @click="reload">搜索</button>
      <button v-if="keyword || category || status" class="btn-secondary" @click="keyword = category = status = ''; reload()">清空筛选</button>
      <div class="view-toggle">
        <button class="toggle-btn" :class="{ active: viewMode === 'table' }" @click="viewMode = 'table'">列表</button>
        <button class="toggle-btn" :class="{ active: viewMode === 'grid' }" @click="viewMode = 'grid'">卡片</button>
      </div>
    </div>

    <!-- 列表 / 卡片 -->
    <div v-if="loading" class="card loading-hint">
      <el-skeleton :rows="5" animated />
    </div>
    <div v-else-if="!sops.length" class="card empty-state">
      <h3>没有找到匹配的 SOP</h3>
      <p>调整搜索条件，或创建 / 导入一个新的 SOP</p>
    </div>

    <!-- 表格视图 -->
    <div v-else-if="viewMode === 'table'" class="card table-card">
      <table class="data-table">
        <thead>
          <tr>
            <th>SOP 名称</th>
            <th>分类</th>
            <th>周期</th>
            <th>版本</th>
            <th>状态</th>
            <th>更新时间</th>
            <th style="text-align:right">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="sop in sops" :key="sop.id" @click="router.push(`/sop/${sop.id}/edit`)">
            <td>
              <div class="sop-title">{{ sop.title }}</div>
              <div class="sop-desc-sub">{{ sop.description || '暂无描述' }}</div>
            </td>
            <td><span class="cat-pill">{{ sop.category || '-' }}</span></td>
            <td>{{ sop.period && sop.period !== 'none' ? periodLabel(sop.period) : '单次' }}</td>
            <td><code>v{{ sop.version ?? 1 }}</code></td>
            <td><span class="status-tag" :class="sop.status">{{ statusLabel(sop.status) }}</span></td>
            <td class="muted-cell">{{ formatDate(sop.updatedAt) }}</td>
            <td style="text-align:right" @click.stop>
              <div class="row-actions">
                <button class="btn-xs" @click="router.push(`/sop/${sop.id}/versions`)">版本</button>
                <button class="btn-xs" @click="handleExport(sop)">导出</button>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <!-- 卡片视图 -->
    <div v-else class="sop-grid">
      <div v-for="sop in sops" :key="sop.id" class="card sop-card" @click="router.push(`/sop/${sop.id}/edit`)">
        <div class="card-top">
          <span class="cat-pill">{{ sop.category || '通用' }}</span>
          <span class="status-tag" :class="sop.status">{{ statusLabel(sop.status) }}</span>
        </div>
        <h3 class="sop-title">{{ sop.title }}</h3>
        <p class="sop-desc">{{ sop.description || '暂无描述' }}</p>
        <div class="card-foot">
          <span class="muted-cell">v{{ sop.version ?? 1 }} · {{ formatDate(sop.updatedAt) }}</span>
          <div class="row-actions" @click.stop>
            <button class="btn-xs" @click="router.push(`/sop/${sop.id}/versions`)">版本</button>
            <button class="btn-xs" @click="handleExport(sop)">导出</button>
          </div>
        </div>
      </div>
    </div>

    <!-- 回收站对话框 -->
    <div class="dialog-overlay" v-if="showRecycleBin" @click.self="showRecycleBin = false">
      <div class="recycle-dialog">
        <div class="dialog-head">
          <h3>回收站</h3>
          <button class="dialog-close" @click="showRecycleBin = false">✕</button>
        </div>
        <div v-if="recycleLoading" class="loading-hint">加载中...</div>
        <div v-else-if="!deletedSops.length" class="empty-hint">回收站为空</div>
        <div v-else class="recycle-list">
          <div v-for="sop in deletedSops" :key="sop.id" class="recycle-item">
            <div class="recycle-info">
              <span class="recycle-title">{{ sop.title }}</span>
              <span class="recycle-date">删除于 {{ formatDate(sop.updatedAt) }}</span>
            </div>
            <div class="recycle-actions">
              <button class="btn-xs" @click="handleRestore(sop)">恢复</button>
              <button class="btn-xs danger" @click="handlePurge(sop)">彻底删除</button>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 分页 -->
    <div class="pager" v-if="total > pageSize">
      <button class="pager-btn" :disabled="page <= 1" @click="page--; loadSops()">上一页</button>
      <span>第 {{ page }} 页</span>
      <button class="pager-btn" :disabled="sops.length < pageSize" @click="page++; loadSops()">下一页</button>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * PC 端 SOP 库（4.3）- 支持表格/卡片双视图
 */
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useSopStore } from '@/stores/sop'

interface SopRow {
  id: number
  title: string
  description?: string
  category?: string
  period?: string
  status: string
  version?: number
  updatedAt?: string
}

const router = useRouter()
const authStore = useAuthStore()
const sopStore = useSopStore()

const orgId = computed(() => authStore.currentOrgId)
const scopeLabel = computed(() =>
  orgId.value && authStore.currentOrg ? `${authStore.currentOrg.name} 组织空间` : '个人私有空间')

const viewMode = ref<'table' | 'grid'>('table')
const keyword = ref('')
const category = ref('')
const status = ref('')
const page = ref(1)
const pageSize = 20
const sops = ref<SopRow[]>([])
const total = ref(0)
const loading = ref(false)
const importing = ref(false)
const importInput = ref<HTMLInputElement | null>(null)

// ---------- 回收站（4.8） ----------
const showRecycleBin = ref(false)
const recycleLoading = ref(false)
const deletedSops = ref<SopRow[]>([])

async function openRecycleBin() {
  showRecycleBin.value = true
  recycleLoading.value = true
  try {
    const res: any = await sopStore.fetchRecycleBin()
    if (res.code === 200) {
      deletedSops.value = Array.isArray(res.data) ? res.data : []
    }
  } finally {
    recycleLoading.value = false
  }
}

async function handleRestore(sop: SopRow) {
  const res: any = await sopStore.restoreFromRecycleBin(sop.id)
  if (res.code !== 200) {
    ElMessage.error(res.message || '恢复失败')
    return
  }
  ElMessage.success(`已恢复「${sop.title}」`)
  deletedSops.value = deletedSops.value.filter(s => s.id !== sop.id)
  reload()
}

async function handlePurge(sop: SopRow) {
  try {
    await ElMessageBox.confirm(
      `确定彻底删除「${sop.title}」吗？删除后无法恢复。`,
      '彻底删除',
      { confirmButtonText: '彻底删除', cancelButtonText: '取消', type: 'warning' },
    )
  } catch { return }
  const res: any = await sopStore.purgeFromRecycleBin(sop.id)
  if (res.code !== 200) {
    ElMessage.error(res.message || '删除失败')
    return
  }
  ElMessage.success('已彻底删除')
  deletedSops.value = deletedSops.value.filter(s => s.id !== sop.id)
}

const PERIOD_LABELS: Record<string, string> = {
  daily: '每天', weekly: '每周', monthly: '每月', yearly: '每年',
}
const periodLabel = (p: string) => PERIOD_LABELS[p] || p
const STATUS_LABELS: Record<string, string> = {
  published: '已发布', draft: '草稿', pending_review: '审核中', rejected: '已驳回',
}
const statusLabel = (s: string) => STATUS_LABELS[s] || s

const formatDate = (d?: string) => {
  if (!d) return '-'
  return d.replace('T', ' ').substring(0, 10)
}

function reload() {
  page.value = 1
  loadSops()
}

async function loadSops() {
  loading.value = true
  try {
    const res: any = await request.get('/sop/my', {
      params: {
        page: page.value,
        size: pageSize,
        orgId: orgId.value,
        keyword: keyword.value || undefined,
        category: category.value || undefined,
        status: status.value || undefined,
      },
    })
    if (res.code === 200) {
      sops.value = res.data.records || []
      total.value = res.data.total || 0
    }
  } finally {
    loading.value = false
  }
}

async function handleExport(sop: SopRow) {
  try {
    const res = await fetch(`/api/sop/${sop.id}/export`, {
      headers: { Authorization: `Bearer ${localStorage.getItem('bf_token')}` },
    })
    if (!res.ok) throw new Error('导出失败')
    const blob = await res.blob()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `${sop.title}.xlsx`
    a.click()
    URL.revokeObjectURL(url)
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '导出失败')
  }
}

function downloadTemplate() {
  const csv = '序号,步骤标题,步骤说明,预计时长(分钟),检查项(用;分隔)\n1,示例步骤标题,示例说明,10,检查项A;检查项B\n'
  const blob = new Blob(['\ufeff' + csv], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = 'SOP导入模板.csv'
  a.click()
  URL.revokeObjectURL(url)
  ElMessage.info('请按模板填写后另存为 .xlsx 再导入（检查项用英文分号分隔）')
}

async function handleImport(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  let title: string
  try {
    const result = await ElMessageBox.prompt('导入后将生成一个 SOP 草稿，请填写标题', '导入 SOP', {
      confirmButtonText: '导入',
      cancelButtonText: '取消',
      inputPlaceholder: '输入导入后的 SOP 标题',
      inputPattern: /\S+/,
      inputErrorMessage: '标题不能为空',
    })
    title = (result.value || '').trim()
  } catch {
    return
  }
  importing.value = true
  try {
    const form = new FormData()
    form.append('file', file)
    const res: any = await request.post('/sop/import', form, {
      params: { title, orgId: orgId.value },
      headers: { 'Content-Type': 'multipart/form-data' },
    })
    if (res.code !== 200 || !res.data?.id) {
      ElMessage.error(res.message || '导入失败')
      return
    }
    ElMessage.success('导入成功，已生成草稿')
    reload()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '导入失败')
  } finally {
    importing.value = false
  }
}

onMounted(loadSops)
watch(orgId, reload)
</script>

<style scoped>
.sop-library-page { display: flex; flex-direction: column; gap: 16px; }
.page-header { display: flex; justify-content: space-between; align-items: flex-end; flex-wrap: wrap; gap: 12px; }
.page-title { font-size: 22px; font-weight: 700; color: var(--color-text-primary); margin: 0 0 2px; }
.page-desc { font-size: 13px; color: var(--color-text-secondary); margin: 0; }
.header-actions { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.import-label { display: inline-flex; }

.btn-primary {
  height: 34px; padding: 0 14px; background: var(--color-primary); color: #fff;
  border: none; border-radius: 8px; font-size: 13px; font-weight: 600;
}
.btn-secondary {
  height: 34px; padding: 0 14px; background: var(--color-bg-elevated); color: var(--color-text-primary);
  border: 1px solid var(--color-border); border-radius: 8px; font-size: 13px; font-weight: 500;
}
.btn-secondary:hover { background: var(--color-bg-hover); }

.toolbar { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
.search-input {
  flex: 1; min-width: 200px; height: 36px; padding: 0 12px;
  border: 1px solid var(--color-border); border-radius: 8px;
  font-size: 13.5px; background: var(--color-bg-elevated); color: var(--color-text-primary); outline: none;
}
.search-input:focus { border-color: var(--color-primary); }
.filter-select {
  height: 36px; padding: 0 10px; border: 1px solid var(--color-border);
  border-radius: 8px; font-size: 13px; background: var(--color-bg-elevated); color: var(--color-text-primary); outline: none;
}

.view-toggle {
  display: inline-flex; padding: 3px; background: var(--color-bg-surface);
  border: 1px solid var(--color-border); border-radius: 8px; gap: 2px;
}
.toggle-btn {
  padding: 4px 12px; border-radius: 6px; border: none; background: transparent;
  font-size: 12.5px; font-weight: 600; color: var(--color-text-secondary);
}
.toggle-btn.active { background: var(--color-bg-elevated); color: var(--color-text-primary); box-shadow: var(--shadow-xs); }

.table-card { overflow: hidden; }
.data-table { width: 100%; border-collapse: collapse; }
.data-table th {
  text-align: left; padding: 11px 16px; font-size: 12px; font-weight: 600;
  color: var(--color-text-muted); background: var(--color-bg-surface); border-bottom: 1px solid var(--color-border);
}
.data-table td { padding: 13px 16px; border-bottom: 1px solid var(--color-border); font-size: 13.5px; }
.data-table tbody tr { cursor: pointer; transition: background 0.15s; }
.data-table tbody tr:hover { background: var(--color-bg-hover); }

.sop-title { font-size: 14px; font-weight: 600; color: var(--color-text-primary); }
.sop-desc-sub { font-size: 12px; color: var(--color-text-muted); margin-top: 2px; max-width: 420px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.cat-pill { font-size: 11.5px; font-weight: 600; padding: 2px 9px; border-radius: 99px; background: var(--color-bg-surface); color: var(--color-text-secondary); }
.muted-cell { font-size: 12.5px; color: var(--color-text-muted); }

.status-tag { padding: 2px 9px; border-radius: 99px; font-size: 11.5px; font-weight: 600; white-space: nowrap; }
.status-tag.published { background: var(--color-success-subtle); color: var(--color-success); }
.status-tag.draft { background: var(--color-bg-surface); color: var(--color-text-secondary); }
.status-tag.pending_review, .status-tag.rejected { background: var(--color-warning-subtle); color: var(--color-warning); }

.row-actions { display: inline-flex; gap: 6px; }
.btn-xs {
  height: 26px; padding: 0 10px; border: 1px solid var(--color-border);
  border-radius: 6px; background: var(--color-bg-elevated); color: var(--color-text-secondary); font-size: 12px;
}
.btn-xs:hover { color: var(--color-text-primary); border-color: var(--color-border-hover); }
.btn-xs.danger { color: var(--color-error); border-color: var(--color-error-subtle); }

.sop-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 14px; }
.sop-card { padding: 16px; cursor: pointer; display: flex; flex-direction: column; gap: 8px; transition: border-color 0.15s; }
.sop-card:hover { border-color: var(--color-primary-border); }
.card-top { display: flex; justify-content: space-between; align-items: center; }
.sop-desc { font-size: 12.5px; color: var(--color-text-secondary); display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.card-foot { margin-top: auto; padding-top: 10px; border-top: 1px solid var(--color-border); display: flex; justify-content: space-between; align-items: center; }

.loading-hint, .empty-state { padding: 48px 24px; text-align: center; color: var(--color-text-secondary); }
.empty-state h3 { color: var(--color-text-primary); margin-bottom: 4px; }
.empty-hint { padding: 24px; text-align: center; color: var(--color-text-muted); }

.pager { display: flex; justify-content: center; align-items: center; gap: 14px; margin-top: 8px; font-size: 13px; color: var(--color-text-secondary); }
.pager-btn {
  height: 30px; padding: 0 14px; border: 1px solid var(--color-border);
  border-radius: 6px; background: var(--color-bg-elevated); color: var(--color-text-primary); font-size: 13px;
}
.pager-btn:disabled { opacity: 0.5; cursor: default; }

.dialog-overlay { position: fixed; inset: 0; background: var(--color-bg-overlay); backdrop-filter: blur(4px); display: flex; align-items: center; justify-content: center; z-index: 300; }
.recycle-dialog {
  width: 560px; max-width: 92vw; max-height: 70vh; overflow-y: auto;
  background: var(--color-bg-elevated); border: 1px solid var(--color-border); border-radius: var(--radius-lg); padding: 20px 24px;
}
.dialog-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }
.dialog-head h3 { font-size: 16px; font-weight: 700; }
.dialog-close { background: none; border: none; font-size: 16px; color: var(--color-text-muted); }
.recycle-list { display: flex; flex-direction: column; gap: 8px; }
.recycle-item { display: flex; justify-content: space-between; align-items: center; padding: 10px 12px; border: 1px solid var(--color-border); border-radius: var(--radius-md); }
.recycle-title { font-size: 13.5px; font-weight: 600; display: block; }
.recycle-date { font-size: 12px; color: var(--color-text-muted); }
.recycle-actions { display: flex; gap: 6px; }
</style>
