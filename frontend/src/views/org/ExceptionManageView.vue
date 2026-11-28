<template>
  <div class="exception-page">
    <div class="page-header">
      <h2 class="page-title">🛠 异常处理</h2>
      <p class="page-desc">需要你处理的执行异常：你创建的 SOP 或你管理的组织内的异常</p>
    </div>

    <div class="filter-tabs">
      <button class="filter-tab" :class="{ active: filter === 'pending' }" @click="switchFilter('pending')">
        待处理 ({{ pendingCount }})
      </button>
      <button class="filter-tab" :class="{ active: filter === 'resolved' }" @click="switchFilter('resolved')">
        已处理
      </button>
      <button class="filter-tab" :class="{ active: filter === '' }" @click="switchFilter('')">
        全部
      </button>
    </div>

    <div v-if="loading" class="loading-hint">加载中...</div>
    <div v-else-if="!items.length" class="empty-state">
      <span class="empty-icon">🎉</span>
      <h3>{{ filter === 'pending' ? '没有待处理的异常' : '暂无异常记录' }}</h3>
      <p>执行中出现异常时会出现在这里</p>
    </div>

    <div v-else class="exception-list">
      <div v-for="item in items" :key="item.id" class="card exception-card" :class="item.status">
        <div class="exception-head">
          <span class="type-tag">{{ typeLabel(item.type) }}</span>
          <span class="status-tag" :class="item.status === 'pending' ? 'tag-red' : 'tag-green'">
            {{ item.status === 'pending' ? '待处理' : '已处理' }}
          </span>
          <span class="reported-time">{{ formatDate(item.reportedAt) }}</span>
        </div>

        <div class="exception-body">
          <p class="description">{{ item.description }}</p>
          <div class="meta-row">
            <span v-if="item.sopTitle">📋 {{ item.sopTitle }}<template v-if="item.stepIndex"> · 第 {{ item.stepIndex }} 步</template></span>
            <span v-if="item.reporterName">👤 {{ item.reporterName }}</span>
          </div>

          <!-- 现场照片 -->
          <div class="photo-row" v-if="imageUrlsOf(item).length">
            <img
              v-for="url in imageUrlsOf(item)"
              :key="url"
              :src="url"
              class="exception-photo"
              @click="previewPhotos(item)"
            />
          </div>

          <div class="resolution" v-if="item.status === 'resolved'">
            <strong>处理说明：</strong>{{ item.resolution }}
            <span class="resolver">— {{ item.resolvedByName || '管理员' }} · {{ formatDate(item.resolvedAt) }}</span>
          </div>
        </div>

        <div class="exception-actions" v-if="item.status === 'pending'">
          <button class="btn-secondary" @click="openExecute(item)">查看执行</button>
          <button class="btn-primary" @click="openResolve(item)">标记已处理</button>
        </div>
      </div>
    </div>

    <!-- 处理对话框 -->
    <div class="dialog-overlay" v-if="resolving" @click.self="resolving = false">
      <div class="dialog">
        <div class="dialog-header">
          <h3>标记异常已处理</h3>
          <button class="dialog-close" @click="resolving = false">×</button>
        </div>
        <div class="dialog-body">
          <p class="dialog-hint">处理完成后，执行人可以继续执行该任务。</p>
          <textarea
            v-model="resolution"
            class="resolution-input"
            placeholder="请填写处理说明（必填），如：已更换故障部件、已联系现场人员处理..."
            rows="4"
          ></textarea>
        </div>
        <div class="dialog-footer">
          <button class="btn-secondary" @click="resolving = false">取消</button>
          <button class="btn-primary" :disabled="submitting || !resolution.trim()" @click="handleResolve">
            {{ submitting ? '提交中...' : '确认处理' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端异常处理看板
 * - 展示我可处理的异常（SOP 由我创建，或所在组织由我担任管理员）
 * - 待处理的异常可以填写处理说明并标记完成，处理完成后执行人可继续执行
 */
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getManageableExceptions, resolveException, parseExceptionImages, type ExceptionView } from '@/api/exception'

const router = useRouter()

const loading = ref(false)
const items = ref<ExceptionView[]>([])
const filter = ref<'pending' | 'resolved' | ''>('pending')

const resolving = ref(false)
const submitting = ref(false)
const resolution = ref('')
const resolvingItem = ref<ExceptionView | null>(null)

const pendingCount = computed(() => items.value.filter(i => i.status === 'pending').length)

const TYPE_LABELS: Record<string, string> = {
  abnormal: '执行异常', timeout: '执行超时', error: '操作错误',
}
const typeLabel = (t: string) => TYPE_LABELS[t] || '异常'

const formatDate = (d?: string | null) => {
  if (!d) return '-'
  return d.replace('T', ' ').substring(0, 16)
}

const imageUrlsOf = (item: ExceptionView) => parseExceptionImages(item.imageUrls)

/** 点击照片放大查看 */
function previewPhotos(item: ExceptionView) {
  const urls = imageUrlsOf(item)
  if (urls.length) window.open(urls[0], '_blank')
}

function switchFilter(target: 'pending' | 'resolved' | '') {
  if (filter.value === target) return
  filter.value = target
  loadItems()
}

async function loadItems() {
  loading.value = true
  try {
    items.value = await getManageableExceptions(filter.value || undefined)
  } catch {
    ElMessage.error('加载异常列表失败')
  } finally {
    loading.value = false
  }
}

function openExecute(item: ExceptionView) {
  router.push(`/execution/${item.executionId}`)
}

function openResolve(item: ExceptionView) {
  resolvingItem.value = item
  resolution.value = ''
  resolving.value = true
}

async function handleResolve() {
  if (!resolvingItem.value || !resolution.value.trim()) return
  submitting.value = true
  try {
    // 后端业务失败时 HTTP 仍为 200，必须按返回码判断
    const res = await resolveException(resolvingItem.value.id, resolution.value.trim())
    if (res.code !== 200) {
      ElMessage.error(res.message || '操作失败')
      return
    }
    ElMessage.success('已标记处理完成')
    resolving.value = false
    await loadItems()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    submitting.value = false
  }
}

onMounted(loadItems)
</script>

<style scoped>
.exception-page { max-width: 880px; margin: 0 auto; }
.page-header { margin-bottom: 20px; }
.page-title { margin: 0 0 6px; font-size: 26px; font-weight: 700; }
.page-desc { margin: 0; font-size: 14px; color: var(--color-text-secondary); }

.filter-tabs { display: flex; gap: 0; background: var(--color-bg-light-elevated); padding: 8px 12px; border-radius: var(--radius-xl); margin-bottom: 16px; width: fit-content; }
.filter-tab { padding: 6px 16px; border: none; background: transparent; border-radius: var(--radius-full); font-size: 14px; color: var(--color-text-light-secondary); cursor: pointer; }
.filter-tab.active { background: #E8ECFF; color: var(--color-primary); font-weight: 600; }

.loading-hint { padding: 24px 0; text-align: center; color: var(--color-text-muted, #999); font-size: 14px; }
.empty-state { text-align: center; padding: 56px 0; color: var(--color-text-secondary); }
.empty-icon { font-size: 44px; display: block; margin-bottom: 8px; }
.empty-state h3 { margin: 0 0 4px; color: var(--color-text-primary); }
.empty-state p { margin: 0; font-size: 14px; }

.exception-list { display: flex; flex-direction: column; gap: 12px; }
.exception-card { background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 16px 20px; border-left: 4px solid transparent; }
.exception-card.pending { border-left-color: var(--color-error); }
.exception-card.resolved { border-left-color: var(--color-success); }

.exception-head { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
.type-tag { padding: 2px 10px; border-radius: 12px; background: #EEF1F6; font-size: 12px; font-weight: 600; color: var(--color-text-secondary); }
.status-tag { padding: 2px 10px; border-radius: 12px; font-size: 12px; font-weight: 600; }
.tag-red { background: #FFECE8; color: var(--color-error); }
.tag-green { background: #E9F9EE; color: var(--color-success); }
.reported-time { margin-left: auto; font-size: 12px; color: var(--color-text-muted, #999); }

.description { margin: 0 0 8px; font-size: 14px; line-height: 1.6; color: var(--color-text-primary); }
.meta-row { display: flex; gap: 16px; flex-wrap: wrap; font-size: 13px; color: var(--color-text-secondary); margin-bottom: 8px; }

.photo-row { display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; }
.exception-photo { width: 72px; height: 72px; object-fit: cover; border-radius: var(--radius-md); cursor: pointer; }

.resolution { font-size: 13px; color: var(--color-text-secondary); background: #F6FFED; border-radius: var(--radius-md); padding: 10px 12px; line-height: 1.6; }
.resolver { display: block; margin-top: 4px; font-size: 12px; color: var(--color-text-muted, #999); }

.exception-actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 10px; }
.btn-primary { height: 32px; padding: 0 16px; background: var(--color-primary); color: #fff; border: none; border-radius: var(--radius-md); font-size: 13px; font-weight: 600; cursor: pointer; }
.btn-primary:disabled { opacity: 0.5; cursor: default; }
.btn-secondary { height: 32px; padding: 0 16px; background: var(--color-bg-light-elevated); color: var(--color-text-light-secondary); border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); font-size: 13px; cursor: pointer; }

.dialog-overlay { position: fixed; inset: 0; background: rgba(0,0,0,0.4); display: flex; align-items: center; justify-content: center; z-index: 300; }
.dialog { width: 480px; background: var(--color-bg-light-elevated); border-radius: var(--radius-lg); padding: 20px 24px; }
.dialog-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; }
.dialog-header h3 { margin: 0; font-size: 16px; }
.dialog-close { background: none; border: none; font-size: 18px; cursor: pointer; color: var(--color-text-muted, #999); }
.dialog-hint { margin: 0 0 10px; font-size: 13px; color: var(--color-text-secondary); }
.resolution-input { width: 100%; box-sizing: border-box; border: 1.5px solid var(--color-border-light); border-radius: var(--radius-md); padding: 10px 12px; font-size: 14px; resize: vertical; }
.dialog-footer { display: flex; justify-content: flex-end; gap: 10px; margin-top: 14px; }
</style>
