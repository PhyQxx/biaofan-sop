<template>
  <div class="sop-library-page">
    <div class="page-header">
      <h2 class="page-title">📚 SOP 库</h2>
      <div class="header-actions">
        <label class="import-label">
          <input type="file" accept=".xlsx,.xls" ref="importInput" @change="handleImport" hidden />
          <button class="btn-secondary" :disabled="importing" @click="importInput?.click()">
            {{ importing ? '导入中...' : '📥 导入 Excel' }}
          </button>
        </label>
        <button class="btn-secondary" @click="downloadTemplate">📄 下载导入模板</button>
        <button class="btn-secondary" @click="openRecycleBin">🗑 回收站</button>
        <button class="btn-primary" @click="router.push('/sop/new')">＋ 新建 SOP</button>
      </div>
    </div>
    <p class="page-desc">{{ scopeLabel }} · 共 {{ total }} 个 SOP</p>

    <!-- 搜索与筛选 -->
    <div class="toolbar">
      <input
        v-model="keyword"
        class="search-input"
        placeholder="搜索标题或描述..."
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
    </div>

    <!-- 列表 -->
    <div v-if="loading" class="loading-hint">加载中...</div>
    <div v-else-if="!sops.length" class="empty-state">
      <span class="empty-icon">📚</span>
      <h3>没有找到 SOP</h3>
      <p>调整搜索条件，或创建 / 导入一个新的 SOP</p>
    </div>
    <div v-else class="sop-list">
      <div v-for="sop in sops" :key="sop.id" class="sop-row" @click="router.push(`/sop/${sop.id}/edit`)">
        <div class="sop-main">
          <div class="sop-title-row">
            <span class="sop-title">{{ sop.title }}</span>
            <span class="status-tag" :class="sop.status">{{ statusLabel(sop.status) }}</span>
          </div>
          <p class="sop-desc">{{ sop.description || '暂无描述' }}</p>
          <div class="sop-meta">
            <span>{{ sop.category || '-' }}</span>
            <span v-if="sop.period && sop.period !== 'none'">{{ periodLabel(sop.period) }}</span>
            <span>v{{ sop.version ?? 1 }}</span>
            <span>更新于 {{ formatDate(sop.updatedAt) }}</span>
          </div>
        </div>
        <div class="sop-actions" @click.stop>
          <button class="btn-xs" @click="router.push(`/sop/${sop.id}/versions`)">版本</button>
          <button class="btn-xs" @click="handleExport(sop)">导出</button>
        </div>
      </div>
    </div>

    <!-- 回收站对话框 -->
    <div class="dialog-overlay" v-if="showRecycleBin" @click.self="showRecycleBin = false">
      <div class="recycle-dialog">
        <div class="dialog-head">
          <h3>🗑 回收站</h3>
          <button class="dialog-close" @click="showRecycleBin = false">×</button>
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
      <button class="pager-btn" :disabled="page <= 1" @click="page--; loadSops()">◀ 上一页</button>
      <span>第 {{ page }} 页</span>
      <button class="pager-btn" :disabled="sops.length < pageSize" @click="page++; loadSops()">下一页 ▶</button>
    </div>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端 SOP 库（4.3）
 * - 搜索（标题/描述）、分类与状态筛选、分页
 * - Excel 导入（生成草稿）与单 SOP 导出
 * - 组织空间下展示该组织的 SOP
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
  /** 执行周期：none / daily / weekly / monthly / yearly */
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
  orgId.value && authStore.currentOrg ? `${authStore.currentOrg.name} 组织空间` : '个人空间')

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
  daily: '每天执行', weekly: '每周执行', monthly: '每月执行', yearly: '每年执行',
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

/** 单 SOP 导出 Excel */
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

/** 下载导入模板（CSV，列头与 Excel 一致） */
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

/** Excel 导入为草稿 */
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

// 切换组织空间后重新加载
watch(orgId, reload)
</script>

<style scoped>
.sop-library-page { max-width: 920px; margin: 0 auto; }
.page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 4px; }
.page-title { margin: 0; font-size: 26px; font-weight: 700; }
.page-desc { margin: 0 0 16px; font-size: 13px; color: var(--color-text-secondary); }
.header-actions { display: flex; gap: 10px; align-items: center; }
.btn-primary { height: 34px; padding: 0 16px; background: var(--color-primary); color: #fff; border: none; border-radius: var(--radius-md); font-size: 13px; font-weight: 600; cursor: pointer; }
.btn-secondary { height: 34px; padding: 0 16px; background: var(--color-bg-light-elevated); color: var(--color-text-light-primary); border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); font-size: 13px; cursor: pointer; }
.btn-secondary:disabled { opacity: 0.6; cursor: default; }
.import-label { display: inline-flex; }

.toolbar { display: flex; gap: 10px; margin-bottom: 14px; }
.search-input { flex: 1; height: 36px; padding: 0 12px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); font-size: 14px; background: #fff; }
.filter-select { height: 36px; padding: 0 10px; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); font-size: 13px; background: #fff; }

.loading-hint { padding: 32px 0; text-align: center; color: var(--color-text-muted, #999); font-size: 14px; }
.empty-state { text-align: center; padding: 56px 0; color: var(--color-text-secondary); }
.empty-icon { font-size: 44px; display: block; margin-bottom: 8px; }
.empty-state h3 { margin: 0 0 4px; color: var(--color-text-primary); }
.empty-state p { margin: 0; font-size: 14px; }

.sop-list { display: flex; flex-direction: column; gap: 8px; }
.sop-row {
  display: flex; justify-content: space-between; align-items: center; gap: 16px;
  background: var(--color-bg-light-elevated); border-radius: var(--radius-lg);
  padding: 14px 18px; cursor: pointer; transition: var(--transition-fast);
  border: 1px solid transparent;
}
.sop-row:hover { border-color: #D0D8FF; }
.sop-main { flex: 1; min-width: 0; }
.sop-title-row { display: flex; align-items: center; gap: 10px; margin-bottom: 4px; }
.sop-title { font-size: 15px; font-weight: 600; color: var(--color-text-light-primary); }
.status-tag { padding: 1px 10px; border-radius: 12px; font-size: 12px; white-space: nowrap; }
.status-tag.published { background: #E8F3FF; color: var(--color-primary); }
.status-tag.draft { background: #F0F1F5; color: var(--color-text-secondary); }
.status-tag.pending_review, .status-tag.rejected { background: #FFF6E0; color: #D48806; }
.sop-desc { margin: 0 0 6px; font-size: 13px; color: var(--color-text-secondary); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.sop-meta { display: flex; gap: 14px; font-size: 12px; color: var(--color-text-muted, #999); }
.sop-actions { display: flex; gap: 6px; flex-shrink: 0; }
.btn-xs { height: 28px; padding: 0 12px; border: 1px solid var(--color-border-light); border-radius: var(--radius-sm); background: #fff; font-size: 12px; cursor: pointer; }

.pager { display: flex; justify-content: center; align-items: center; gap: 14px; margin-top: 18px; font-size: 13px; color: var(--color-text-secondary); }
.pager-btn { height: 30px; padding: 0 14px; border: 1px solid var(--color-border-light); border-radius: var(--radius-sm); background: #fff; font-size: 13px; cursor: pointer; }
.pager-btn:disabled { opacity: 0.5; cursor: default; }

/* 回收站对话框 */
.dialog-overlay { position: fixed; inset: 0; background: rgba(0,0,0,0.4); display: flex; align-items: center; justify-content: center; z-index: 300; }
.recycle-dialog { width: 560px; max-height: 70vh; overflow-y: auto; background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 20px 24px; }
.dialog-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; }
.dialog-head h3 { margin: 0; font-size: 16px; }
.dialog-close { background: none; border: none; font-size: 18px; cursor: pointer; color: var(--color-text-muted, #999); }
.recycle-list { display: flex; flex-direction: column; gap: 8px; }
.recycle-item { display: flex; justify-content: space-between; align-items: center; padding: 10px 12px; border: 1px solid var(--color-border-light); border-radius: var(--radius-md); }
.recycle-title { font-size: 14px; font-weight: 600; display: block; }
.recycle-date { font-size: 12px; color: var(--color-text-muted, #999); }
.recycle-actions { display: flex; gap: 6px; }
</style>
