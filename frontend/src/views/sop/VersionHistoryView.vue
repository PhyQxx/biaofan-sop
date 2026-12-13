<template>
  <div class="version-topbar">
    <button class="btn-back" @click="router.push(`/sop/${sopId}/edit`)">← 编辑器</button>
    <div class="topbar-title">版本历史 · 已选 {{ selectedIds.length }} / 2</div>
    <div class="topbar-right">
      <button
        class="btn-compare"
        :disabled="selectedIds.length !== 2 || diffLoading"
        :title="selectedIds.length === 2 ? '对比勾选的两个版本' : '先在下方勾选两个版本'"
        @click="compareSelected"
      >
        {{ diffLoading ? '对比中...' : '版本对比' }}
      </button>
      <button class="btn-publish" @click="showPublishModal = true">发布新版本</button>
    </div>
  </div>

  <div class="page-body">
      <!-- SOP Info -->
      <div class="sop-info-card" v-if="sop">
        <div class="sop-info-title">{{ sop.title }}</div>
        <div class="sop-info-meta">
          <span>当前版本：v{{ sop.version }}</span>
          <span>•</span>
          <span>{{ statusLabel }}</span>
        </div>
      </div>

      <!-- Version List -->
      <div class="version-list" v-if="versions.length">
        <div v-for="v in versions" :key="v.id" class="version-card" :class="{ current: v.isCurrent }">
          <input
            class="version-select"
            type="checkbox"
            :value="v.id"
            :checked="isVersionSelected(v.id)"
            @change="toggleSelect(v.id)"
            title="勾选两个版本进行对比"
          />
          <div class="version-badge" :class="{ current: v.isCurrent }">
            {{ v.isCurrent ? '当前' : `v${v.version}` }}
          </div>
          <div class="version-body">
            <div class="version-header">
              <div class="version-num">版本 {{ v.version }}</div>
              <div class="version-time">{{ formatDate(v.createdAt) }}</div>
            </div>
            <div class="version-summary" v-if="v.changeSummary">{{ v.changeSummary }}</div>
            <div class="version-summary empty" v-else>无变更说明</div>
          </div>
          <div class="version-actions">
            <button class="btn-text" @click="viewVersion(v)">查看</button>
            <button v-if="!v.isCurrent" class="btn-text" @click="compare(v.version, currentVersionNumber)">与当前对比</button>
            <button v-if="!v.isCurrent" class="btn-rollback" @click="confirmRollback(v)">回滚</button>
          </div>
        </div>
      </div>
      <div v-else class="empty-state">
        <p>暂无版本记录</p>
        <p class="empty-sub">发布 SOP 后将自动创建版本</p>
      </div>
    </div>

    <!-- Publish Modal -->
    <div class="modal-overlay" v-if="showPublishModal" @click.self="showPublishModal = false">
      <div class="modal-card">
        <div class="modal-header">发布新版本</div>
        <div class="modal-body">
          <div class="form-label">变更说明</div>
          <textarea v-model="changeSummary" class="modal-textarea" placeholder="描述本次变更内容..." rows="4"></textarea>
        </div>
        <div class="modal-footer">
          <button class="btn-cancel" @click="showPublishModal = false">取消</button>
          <button class="btn-confirm" @click="doPublish" :disabled="publishing">
            {{ publishing ? '发布中...' : '确认发布' }}
          </button>
        </div>
      </div>
    </div>

    <!-- Version Diff Modal -->
    <div class="modal-overlay" v-if="diff" @click.self="diff = null">
      <div class="modal-card modal-large">
        <div class="modal-header">
          版本对比：v{{ diff.v1 }} → v{{ diff.v2 }}
          <span class="diff-summary" v-if="!diffLoading && changedSteps.length">
            新增 {{ diffCounts.added }} · 删除 {{ diffCounts.removed }} · 修改 {{ diffCounts.modified }}
          </span>
        </div>
        <div class="modal-body">
          <div v-if="diffLoading" class="detail-meta">对比中...</div>
          <div v-else-if="!changedSteps.length" class="detail-summary empty">
            两个版本的步骤内容完全一致
          </div>
          <div v-else class="diff-list">
            <div v-for="step in changedSteps" :key="`${step.type}-${step.oldIndex}-${step.newIndex}`"
                 class="diff-item" :class="`diff-${step.type}`">
              <div class="diff-item-head">
                <span class="diff-type">{{ DIFF_TYPE_LABELS[step.type] || step.type }}</span>
                <span class="diff-title">
                  <template v-if="step.type === 'removed'">
                    第 {{ (step.oldIndex ?? 0) + 1 }} 步 {{ step.title?.oldVal }}
                  </template>
                  <template v-else-if="step.type === 'added'">
                    第 {{ (step.newIndex ?? 0) + 1 }} 步 {{ step.title?.newVal }}
                  </template>
                  <template v-else>{{ step.title?.newVal }}</template>
                </span>
              </div>
              <div class="diff-detail" v-if="step.description?.changed || step.type !== 'modified'">
                <div class="diff-line old" v-if="step.description?.oldVal">{{ step.description.oldVal }}</div>
                <div class="diff-line new" v-if="step.description?.newVal">{{ step.description.newVal }}</div>
              </div>
              <div class="diff-detail" v-if="step.duration?.changed">
                <span class="diff-line old">预计时长 {{ step.duration.oldVal || '-' }} 分钟</span>
                <span class="diff-line new">预计时长 {{ step.duration.newVal || '-' }} 分钟</span>
              </div>
              <div class="diff-detail" v-if="step.removedCheckItems?.length || step.addedCheckItems?.length">
                <span class="diff-line old" v-for="item in step.removedCheckItems" :key="`r-${item}`">☐ {{ item }}</span>
                <span class="diff-line new" v-for="item in step.addedCheckItems" :key="`a-${item}`">☑ {{ item }}</span>
              </div>
            </div>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn-cancel" @click="diff = null">关闭</button>
        </div>
      </div>
    </div>

    <!-- Version Detail Modal -->
    <div class="modal-overlay" v-if="showDetailModal" @click.self="showDetailModal = false">
      <div class="modal-card modal-large">
        <div class="modal-header">版本 {{ selectedVersion?.version }} 详情</div>
        <div class="modal-body">
          <div class="detail-meta">发布时间：{{ formatDate(selectedVersion?.createdAt) }}</div>
          <div class="detail-summary" v-if="selectedVersion?.changeSummary">
            变更说明：{{ selectedVersion.changeSummary }}
          </div>
          <div v-if="versionSteps.length" class="detail-steps">
            <div v-for="(step, idx) in versionSteps" :key="idx" class="detail-step">
              <div class="detail-step-num">{{ getStepNumber(idx) }}</div>
              <div class="detail-step-content">
                <div class="detail-step-title">{{ step.title }}</div>
                <div class="detail-step-desc" v-if="step.description">{{ step.description }}</div>
                <div class="detail-step-check" v-if="step.checkItems && step.checkItems.length">
                  <span class="check-tag">📋 含 {{ step.checkItems.length }} 个检查项</span>
                </div>
              </div>
            </div>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn-cancel" @click="showDetailModal = false">关闭</button>
        </div>
      </div>
    </div>
</template>

<script setup lang="ts">


/**
 * SOP 版本详情对比页
 * - 展示指定版本的完整内容
 * - 支持与当前版本对比
 */
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api'

/** 版本对比结果（与后端 SopDiff 一致） */
interface PropertyDiff {
  oldVal?: string | null
  newVal?: string | null
  changed?: boolean
}
interface StepDiff {
  type: 'added' | 'removed' | 'modified' | 'unchanged'
  oldIndex?: number | null
  newIndex?: number | null
  title?: PropertyDiff | null
  description?: PropertyDiff | null
  duration?: PropertyDiff | null
  addedCheckItems?: string[] | null
  removedCheckItems?: string[] | null
}
interface SopDiff {
  v1: number
  v2: number
  steps: StepDiff[]
}
const DIFF_TYPE_LABELS: Record<string, string> = { added: '新增', removed: '删除', modified: '修改', unchanged: '未变' }

const route = useRoute()
const router = useRouter()
const sopId = Number(route.params.id)

const sop = ref<any>(null)
const versions = ref<any[]>([])
const showPublishModal = ref(false)
const showDetailModal = ref(false)
const selectedVersion = ref<any>(null)
const versionSteps = ref<any[]>([])
const changeSummary = ref('')
const publishing = ref(false)

// ---------- 版本对比 ----------
const selectedIds = ref<number[]>([])
const diff = ref<SopDiff | null>(null)
const diffLoading = ref(false)

const currentVersionNumber = computed(() =>
  versions.value.find(v => v.isCurrent)?.version ?? versions.value[0]?.version)

const isVersionSelected = (id: number) => selectedIds.value.includes(id)

/** 最多勾选两个版本：已勾满时再勾选，会替换掉最早勾选的那个 */
function toggleSelect(id: number) {
  if (isVersionSelected(id)) {
    selectedIds.value = selectedIds.value.filter(x => x !== id)
    return
  }
  if (selectedIds.value.length >= 2) {
    selectedIds.value = [selectedIds.value[1], id]
  } else {
    selectedIds.value = [...selectedIds.value, id]
  }
}

const changedSteps = computed(() => (diff.value?.steps ?? []).filter(s => s.type !== 'unchanged'))
const diffCounts = computed(() => {
  const counts = { added: 0, removed: 0, modified: 0 }
  changedSteps.value.forEach((s) => {
    if (s.type === 'added' || s.type === 'removed' || s.type === 'modified') counts[s.type]++
  })
  return counts
})

/** 对比两个版本：v1 为旧版本，v2 为新版本 */
async function compare(v1: number, v2: number) {
  diffLoading.value = true
  diff.value = { v1, v2, steps: [] }
  try {
    const res: any = await request.get(`/sop/${sopId}/diff`, { params: { v1, v2 } })
    if (res.code === 200 && res.data) {
      diff.value = res.data
    } else {
      diff.value = null
      ElMessage.error(res.message || '对比失败')
    }
  } catch (e: unknown) {
    diff.value = null
    ElMessage.error(e instanceof Error ? e.message : '对比失败')
  } finally {
    diffLoading.value = false
  }
}

function compareSelected() {
  const picked = selectedIds.value
    .map(id => versions.value.find(v => v.id === id))
    .filter((v): v is { version: number } => !!v)
    .sort((x, y) => x.version - y.version)
  if (picked.length === 2) compare(picked[0].version, picked[1].version)
}

const getStepNumber = (idx: number) => idx + 1

const statusLabel = computed(() => {
  const s = sop.value?.status
  return s === 'published' ? '已发布' : s === 'draft' ? '草稿' : s
})

const formatDate = (d: string) => {
  if (!d) return '-'
  return new Date(d).toLocaleString('zh-CN', { year: 'numeric', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

const loadVersions = async () => {
  const res: any = await request.get(`/sop/${sopId}/versions`)
  if (res.code === 200) {
    versions.value = res.data || []
  }
}

const loadSop = async () => {
  const res: any = await request.get(`/sop/${sopId}`)
  if (res.code === 200) {
    sop.value = res.data
  }
}

const viewVersion = async (v: any) => {
  selectedVersion.value = v
  try {
    versionSteps.value = (v.content && v.content !== 'null' && v.content !== 'undefined') ? JSON.parse(v.content) : []
  } catch { versionSteps.value = [] }
  showDetailModal.value = true
}

const doPublish = async () => {
  publishing.value = true
  try {
    const res: any = await request.post(`/sop/${sopId}/publish`, {
      changeSummary: changeSummary.value,
    })
    if (res.code === 200) {
      ElMessage.success('新版本发布成功')
      showPublishModal.value = false
      changeSummary.value = ''
      await loadVersions()
      await loadSop()
    } else {
      ElMessage.error(res.message || '发布失败')
    }
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : '发布失败'
    ElMessage.error(msg)
  } finally {
    publishing.value = false
  }
}

const confirmRollback = async (v: any) => {
  try {
    await ElMessageBox.confirm(
      `确定要回滚到版本 v${v.version} 吗？这将创建新版本记录。`,
      '确认回滚',
      { confirmButtonText: '确认回滚', cancelButtonText: '取消', type: 'warning' }
    )
    const res: any = await request.post(`/sop/${sopId}/rollback/${v.version}`)
    if (res.code === 200) {
      ElMessage.success('回滚成功')
      await loadVersions()
      await loadSop()
    } else {
      ElMessage.error(res.message || '回滚失败')
    }
  } catch (e: unknown) {
    if (e !== 'cancel') {
      const msg = e instanceof Error ? e.message : '回滚失败'
      ElMessage.error(msg)
    }
  }
}

onMounted(async () => {
  await Promise.all([loadSop(), loadVersions()])
})
</script>

<style scoped>
.version-page { min-height: 100vh; background: var(--color-bg-light); }

.version-topbar {
  display: flex; align-items: center; padding: 12px 20px;
  background: var(--color-bg-light-elevated); border-bottom: 1px solid var(--color-border-light); gap: 12px;
  position: sticky; top: 0; z-index: 100;
}
.btn-back { border: none; background: transparent; font-size: 18px; cursor: pointer; padding: 4px 8px; color: var(--color-text-light-primary); }
.topbar-title { flex: 1; font-size: 16px; font-weight: 600; color: var(--color-text-light-primary); text-align: center; }
.btn-publish { height: 32px; padding: 0 14px; background: var(--color-primary); color: white; border: none; border-radius: 8px; font-size: 13px; font-weight: 500; cursor: pointer; }

.page-body { max-width: 720px; margin: 0 auto; padding: 20px; }

.sop-info-card { background: var(--color-bg-light-elevated); border-radius: 12px; padding: 16px 20px; margin-bottom: 20px; border: 1px solid var(--color-border-light); }
.sop-info-title { font-size: 16px; font-weight: 600; color: var(--color-text-light-primary); margin-bottom: 6px; }
.sop-info-meta { display: flex; gap: 8px; font-size: 13px; color: var(--color-text-light-muted); }

.version-list { display: flex; flex-direction: column; gap: 10px; }
.version-card {
  background: var(--color-bg-light-elevated); border-radius: 12px; padding: 16px;
  display: flex; align-items: flex-start; gap: 14px;
  border: 1px solid var(--color-border-light);
}
.version-card.current { border-color: var(--color-primary); background: #F8FAFF; }
.version-badge {
  width: 52px; height: 52px; border-radius: 12px; background: #F0F0F0;
  display: flex; align-items: center; justify-content: center;
  font-size: 12px; font-weight: 700; color: var(--color-text-light-secondary); flex-shrink: 0;
}
.version-badge.current { background: var(--color-primary); color: white; }
.version-body { flex: 1; }
.version-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 6px; }
.version-num { font-size: 14px; font-weight: 600; color: var(--color-text-light-primary); }
.version-time { font-size: 12px; color: var(--color-text-light-muted); }
.version-summary { font-size: 13px; color: var(--color-text-light-secondary); line-height: 1.5; }
.version-summary.empty { color: #CCC; font-style: italic; }
.version-actions { display: flex; flex-direction: column; gap: 6px; }
.btn-text { border: none; background: none; font-size: 13px; color: var(--color-primary); cursor: pointer; padding: 2px 6px; text-align: right; }
.btn-rollback { border: 1px solid var(--color-error); background: none; font-size: 12px; color: var(--color-error); border-radius: 6px; padding: 3px 10px; cursor: pointer; }

.modal-overlay { position: fixed; inset: 0; background: rgba(0,0,0,0.5); display: flex; align-items: center; justify-content: center; z-index: 1000; }
.modal-card { background: var(--color-bg-light-elevated); border-radius: 16px; width: 90%; max-width: 420px; overflow: hidden; }
.modal-large { max-width: 560px; max-height: 80vh; display: flex; flex-direction: column; }
.modal-large .modal-body { overflow-y: auto; flex: 1; }
.modal-header { padding: 18px 20px 14px; font-size: 16px; font-weight: 600; color: var(--color-text-light-primary); border-bottom: 1px solid #F0F0F0; }
.modal-body { padding: 16px 20px; }
.modal-footer { padding: 14px 20px; display: flex; gap: 10px; justify-content: flex-end; border-top: 1px solid #F0F0F0; }
.form-label { font-size: 13px; font-weight: 500; color: var(--color-text-light-secondary); margin-bottom: 8px; }
.modal-textarea { width: 100%; padding: 10px 12px; border: 1.5px solid var(--color-border-light); border-radius: 8px; font-size: 14px; resize: vertical; outline: none; box-sizing: border-box; }
.modal-textarea:focus { border-color: var(--color-primary); box-shadow: 0 0 0 3px rgba(91,127,255,0.10); }
.btn-cancel { height: 38px; padding: 0 18px; background: var(--color-bg-light-elevated); color: var(--color-text-light-primary); border: 1.5px solid var(--color-border-light); border-radius: 8px; font-size: 14px; cursor: pointer; }
.btn-confirm { height: 38px; padding: 0 18px; background: var(--color-primary); color: white; border: none; border-radius: 8px; font-size: 14px; font-weight: 500; cursor: pointer; }
.btn-confirm:disabled { opacity: 0.6; cursor: not-allowed; }

.detail-meta { font-size: 13px; color: var(--color-text-light-muted); margin-bottom: 10px; }
.detail-summary { font-size: 13px; color: var(--color-text-light-secondary); margin-bottom: 14px; padding: 10px; background: var(--color-bg-light); border-radius: 8px; }
.detail-steps { display: flex; flex-direction: column; gap: 10px; }
.detail-step { display: flex; gap: 12px; }
.detail-step-num { width: 24px; height: 24px; background: var(--color-primary); color: white; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 12px; font-weight: 600; flex-shrink: 0; margin-top: 2px; }
.detail-step-content { flex: 1; }
.detail-step-title { font-size: 14px; font-weight: 600; color: var(--color-text-light-primary); margin-bottom: 4px; }
.detail-step-desc { font-size: 13px; color: var(--color-text-light-secondary); margin-bottom: 4px; }
.check-tag { font-size: 12px; color: var(--color-primary); background: #E8ECFF; padding: 2px 8px; border-radius: 4px; }

.empty-state { text-align: center; padding: 60px 0; color: var(--color-text-light-muted); }
.empty-sub { font-size: 13px; margin-top: 6px; }

/* 版本对比 */
.btn-compare { padding: 8px 16px; background: var(--color-bg-light-elevated); color: var(--color-primary); border: 1.5px solid var(--color-primary); border-radius: var(--radius-md); font-size: var(--font-size-sm); font-weight: 600; cursor: pointer; }
.btn-compare:disabled { opacity: 0.5; cursor: default; }
.version-select { margin-right: 12px; flex-shrink: 0; width: 16px; height: 16px; accent-color: var(--color-primary); cursor: pointer; }
.diff-summary { margin-left: 12px; font-size: 13px; font-weight: 400; color: var(--color-text-light-muted); }
.diff-list { display: flex; flex-direction: column; gap: 10px; }
.diff-item { border: 1px solid var(--color-border-light); border-left-width: 4px; border-radius: var(--radius-md); padding: 12px 14px; }
.diff-added { border-left-color: var(--color-success); }
.diff-removed { border-left-color: var(--color-error); background: #FFF8F7; }
.diff-modified { border-left-color: var(--color-warning); }
.diff-item-head { display: flex; align-items: center; gap: 10px; }
.diff-type { flex-shrink: 0; padding: 1px 8px; border-radius: 10px; font-size: 12px; font-weight: 600; background: #EEF1F6; color: var(--color-text-light-secondary); }
.diff-added .diff-type { background: #E9F9EE; color: var(--color-success); }
.diff-removed .diff-type { background: #FFECE8; color: var(--color-error); }
.diff-modified .diff-type { background: #FFF6E0; color: var(--color-warning); }
.diff-title { font-weight: 600; color: var(--color-text-light-primary); }
.diff-detail { display: flex; flex-direction: column; gap: 4px; margin-top: 8px; padding-left: 8px; }
.diff-line { font-size: 13px; line-height: 1.6; white-space: pre-wrap; }
.diff-line.old { color: var(--color-error); text-decoration: line-through; }
.diff-line.new { color: var(--color-success); }
</style>
