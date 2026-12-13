<template>
  <div class="editor-topbar">
    <div class="topbar-left">
      <button class="btn-back" @click="router.back()">← 返回</button>
      <strong>{{ isEdit ? '编辑 SOP' : '新建 SOP' }}</strong>
      <input aria-label="SOP 标题" v-model="form.title" class="title-input" placeholder="输入 SOP 标题..." />
    </div>
    <div class="topbar-right">
      <button v-if="isEdit" class="btn-versions" @click="router.push(`/sop/${route.params.id}/versions`)">版本历史</button>
      <button v-if="isEdit" class="btn-delete" @click="handleDelete">删除</button>
      
      <!-- Actions based on scope and status -->
      <template v-if="form.scope === 'personal'">
        <button class="btn-secondary" @click="handleSave('draft')">保存草稿</button>
        <button class="btn-primary" @click="handleSave('published')">发布 SOP</button>
      </template>
      
      <template v-else>
        <!-- Organizational SOP actions -->
        <template v-if="form.status === 'published'">
          <span class="status-badge active">已发布</span>
          <button class="btn-secondary" @click="handleSave('draft')">保存修改</button>
        </template>
        <template v-else-if="form.status === 'pending_review'">
          <span class="status-badge info">审核中...</span>
        </template>
        <template v-else>
          <button class="btn-secondary" @click="handleSave('draft')">保存草稿</button>
          <button class="btn-primary" @click="handleSave('submit')">提交审核</button>
        </template>
      </template>
    </div>
  </div>

  <div class="editor-body">
      <!-- Left: Step Outline Navigator -->
      <aside class="editor-outline card" v-if="form.content.length > 0">
        <div class="outline-head">步骤大纲 · {{ form.content.length }} 步</div>
        <div class="outline-list">
          <div
            v-for="(step, idx) in form.content"
            :key="'outline-' + idx"
            class="outline-item"
            @click="toggleStep(idx)"
          >
            <span class="outline-num">{{ idx + 1 }}</span>
            <span class="outline-title">{{ step.title || '未命名步骤' }}</span>
          </div>
        </div>
        <button class="btn-outline-add" @click="addStep">+ 添加步骤</button>
      </aside>

      <div class="editor-main">
      <!-- Meta -->
      <div class="meta-row">
        <div class="meta-item">
          <label>归属范围</label>
          <select v-model="form.scope" class="meta-select" :disabled="isEdit">
            <option value="personal">👤 个人私有</option>
            <option v-for="org in userOrganizations" :key="org.id" :value="'org_' + org.id">
              🏢 {{ org.name }}
            </option>
          </select>
        </div>
        <div class="meta-item">
          <label>分类</label>
          <select v-model="form.category" class="meta-select">
            <option value="安全">安全</option>
            <option value="卫生">卫生</option>
            <option value="设备">设备</option>
            <option value="服务">服务</option>
            <option value="培训">培训</option>
            <option value="其他">其他</option>
          </select>
        </div>
        <div class="meta-item">
          <label>执行周期</label>
          <select v-model="form.period" class="meta-select">
            <option value="none">不重复</option>
            <option value="daily">每天</option>
            <option value="weekly">每周</option>
            <option value="monthly">每月</option>
            <option value="yearly">每年</option>
          </select>
        </div>
        <div class="meta-item">
          <label>标签</label>
          <input v-model="tagsInput" class="meta-input" placeholder="多个标签用逗号分隔" />
        </div>
      </div>

      <div class="form-group">
        <label>描述</label>
        <textarea v-model="form.description" class="desc-input" placeholder="简要描述这个 SOP..."></textarea>
      </div>

      <!-- Steps -->
      <div class="steps-section">
        <div class="steps-header">
          <div class="header-left-side">
            <h3>步骤列表</h3>
            <div class="header-actions">
              <button class="btn-link" @click="expandAll">全部展开</button>
              <button class="btn-link" @click="collapseAll">全部折叠</button>
            </div>
          </div>
          <div class="header-right-side">
            <button 
              class="btn-ai-predict" 
              @click="handleAiPredict" 
              :disabled="predicting || !form.title"
              title="根据标题和已有内容，预测接下来的 3 个步骤"
            >
              {{ predicting ? '🤖 正在预测...' : '✨ AI 补全' }}
            </button>
            <button class="btn-add-step" @click="addStep">+ 添加步骤</button>
          </div>
        </div>

        <draggable 
          v-model="form.content" 
          item-key="index"
          handle=".drag-handle"
          ghost-class="ghost-step"
          class="steps-list"
        >
          <template #item="{ element: step, index }">
            <div class="step-card" :class="{ collapsed: isStepCollapsed(index) }">
              <div class="drag-handle">⠿</div>
              <div class="step-num-wrapper" @click="toggleStep(index)">
                <div class="step-num">{{ index + 1 }}</div>
                <span class="collapse-arrow">{{ isStepCollapsed(index) ? '▶' : '▼' }}</span>
              </div>
              <div class="step-content">
                <input v-model="step.title" class="step-title-input" placeholder="步骤标题" @click.stop />
                <template v-if="!isStepCollapsed(index)">
                  <textarea v-model="step.description" class="step-desc-input" placeholder="步骤说明..."></textarea>
                  <div class="step-meta">
                    <div class="meta-field">
                      <label>预计耗时（分钟）</label>
                      <input v-model.number="step.duration" type="number" class="step-duration" placeholder="30" />
                    </div>
                  </div>

                  <!-- 检查项编辑（4.4）：执行时逐项核对 -->
                  <div class="check-items-edit" @click.stop>
                    <div class="check-items-header">
                      <label>检查项（{{ step.checkItems.length }}）</label>
                      <button type="button" class="btn-add-check" @click="addCheckItem(Number(index))">＋ 添加检查项</button>
                    </div>
                    <div class="check-item-edit" v-for="(ci, ciIndex) in step.checkItems" :key="ciIndex">
                      <input v-model="ci.label" class="check-input" placeholder="检查项名称，如：确认电源已关闭" />
                      <label class="check-required-label" title="执行时必须填写才能完成该步骤">
                        <input type="checkbox" v-model="ci.isRequired" />
                        必填
                      </label>
                      <button type="button" class="btn-remove-check" @click="removeCheckItem(Number(index), Number(ciIndex))">✕</button>
                    </div>
                  </div>
                </template>
              </div>
              <div class="step-actions-vertical">
                <button class="btn-remove-step" @click.stop="removeStep(index)" title="删除步骤">✕</button>
                <button class="btn-clone-step" @click.stop="cloneStep(index)" title="克隆步骤">📋</button>
              </div>
            </div>
          </template>
        </draggable>

        <div v-if="form.content.length === 0" class="empty-steps">
          <p>还没有步骤，点击上方"添加步骤"开始</p>
        </div>
      </div>

      <!-- 定时触发配置 -->
      <div v-if="isEdit" class="schedule-section">
        <div class="schedule-header">
          <h3>⏰ 定时触发</h3>
          <div class="schedule-toggle">
            <span class="toggle-label">{{ scheduleTask.enabled ? '已启用' : '已停用' }}</span>
            <button
              class="toggle-btn"
              :class="{ active: scheduleTask.enabled }"
              @click="toggleSchedule"
            >
              <span class="toggle-dot"></span>
            </button>
          </div>
        </div>

        <div class="schedule-body" v-if="scheduleTask.loaded">
          <!-- 当前定时状态 -->
          <div v-if="scheduleTask.current" class="schedule-info">
            <div class="schedule-info-row">
              <span class="info-label">Cron 表达式：</span>
              <code class="cron-expr">{{ scheduleTask.current.cronExpression }}</code>
              <span class="schedule-desc">（{{ cronDesc(scheduleTask.current.cronExpression) }}）</span>
            </div>
            <div class="schedule-info-row">
              <span class="info-label">下次触发：</span>
              <span class="next-fire">{{ formatDateTime(scheduleTask.current.nextFireTime || '') }}</span>
              <span class="status-badge" :class="scheduleTask.current.enabled ? 'active' : 'inactive'">
                {{ scheduleTask.current.enabled ? '运行中' : '已停用' }}
              </span>
            </div>
          </div>

          <!-- 未配置时显示设置表单 -->
          <div v-if="!scheduleTask.current" class="schedule-form">
            <div class="cron-presets">
              <label class="preset-label">快速选择：</label>
              <button v-for="preset in cronPresets" :key="preset.label"
                class="preset-btn"
                :class="{ selected: selectedPreset === preset.label }"
                @click="applyPreset(preset)">
                {{ preset.label }}
              </button>
            </div>

            <div class="cron-builder">
              <div class="cron-row">
                <div class="cron-field">
                  <label>频率</label>
                  <select v-model="scheduleForm.freq" class="cron-select" @change="onFreqChange">
                    <option value="daily">每天</option>
                    <option value="weekly">每周</option>
                    <option value="monthly">每月</option>
                  </select>
                </div>
                <div class="cron-field" v-if="scheduleForm.freq === 'weekly'">
                  <label>星期</label>
                  <select v-model="scheduleForm.weekday" class="cron-select">
                    <option value="1">周一</option>
                    <option value="2">周二</option>
                    <option value="3">周三</option>
                    <option value="4">周四</option>
                    <option value="5">周五</option>
                    <option value="6">周六</option>
                    <option value="7">周日</option>
                  </select>
                </div>
                <div class="cron-field" v-if="scheduleForm.freq === 'monthly'">
                  <label>日期</label>
                  <select v-model="scheduleForm.monthDay" class="cron-select">
                    <option v-for="d in 28" :key="d" :value="d">{{ d }}日</option>
                  </select>
                </div>
                <div class="cron-field">
                  <label>时间</label>
                  <input v-model="scheduleForm.time" type="time" class="cron-time" />
                </div>
              </div>

              <div class="cron-preview">
                <span class="preview-label">Cron：</span>
                <code>{{ buildCron() }}</code>
              </div>

              <!-- 指派给组织成员（3.11，仅组织 SOP） -->
              <div class="schedule-assign" v-if="form.scope.startsWith('org_')">
                <label class="assign-label">指派给（可多选，留空只提醒自己）</label>
                <div class="assign-grid" v-if="orgMembers.length">
                  <label
                    v-for="m in orgMembers.filter(m => m.userId !== myUserId)"
                    :key="m.userId"
                    class="assign-check"
                    :class="{ checked: scheduleForm.assigneeIds.includes(m.userId) }"
                  >
                    <input type="checkbox" :value="m.userId" v-model="scheduleForm.assigneeIds" />
                    <span>{{ m.username }}</span>
                  </label>
                </div>
                <span v-else class="assign-empty">组织内暂无其他成员</span>
              </div>
            </div>

            <div class="schedule-actions">
              <button class="btn-save-schedule" @click="saveSchedule">💾 保存定时</button>
            </div>
          </div>

          <!-- 已配置时的操作 -->
          <div v-else class="schedule-actions-row">
            <button class="btn-reset-schedule" @click="resetSchedule">🗑 删除定时</button>
          </div>
        </div>
      </div>

      </div>

      <!-- AI 助手面板 - 常驻显示 -->
      <div class="ai-panel-wrapper">
        <SopAiPanel
          :sop-id="sopId"
          :visible-tabs="['create', 'review']"
          @apply-sop="handleApplyAiSop"
        />
      </div>
    </div>
</template>

<script setup lang="ts">


/**
 * SOP 编辑器页（新建 / 编辑）
 */
import { ref, reactive, onMounted, onUnmounted, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useSopStore } from '@/stores/sop'
import { useAuthStore } from '@/stores/auth'
import { getOrgMembers } from '@/api/org'
import type { ApiResponse } from '@/types'
import draggable from 'vuedraggable'
import SopAiPanel from '@/components/ai/SopAiPanel.vue'

/** 把历史数据里的检查项统一为对象格式（字符串 → 非必填检查项） */
function normalizeCheckItems(raw: unknown): StepCheckItem[] {
  if (!Array.isArray(raw)) return []
  return raw.map((item) => {
    if (typeof item === 'string') return { label: item, isRequired: false }
    if (item && typeof item === 'object' && 'label' in item) {
      const obj = item as Record<string, unknown>
      return { label: String(obj.label ?? ''), isRequired: !!obj.isRequired }
    }
    return { label: String(item ?? ''), isRequired: false }
  }).filter((c) => c.label)
}

/** 定时任务信息 */
interface ScheduleTaskInfo {
  id: number
  cronExpression: string
  nextFireTime?: string
  enabled: number
}

/** SOP 步骤内容（AI 生成） */
interface AiStepContent {
  title?: string
  description?: string
  duration?: number
}

const route = useRoute()
const router = useRouter()
const sopStore = useSopStore()
const authStore = useAuthStore()

const userOrganizations = computed(() => authStore.userOrganizations)

/** 当前编辑的 SOP ID：新建保存成功后即写入，之后的保存都走更新，避免重复创建 */
const currentId = ref<number | null>(route.params.id ? Number(route.params.id) : null)
const isEdit = computed(() => currentId.value !== null)
const saving = ref(false)
const tagsInput = ref('')

/** 步骤检查项：执行时逐项核对（对象格式与后端 / 移动端约定一致） */
interface StepCheckItem {
  label: string
  isRequired: boolean
}

const form = reactive({
  title: '',
  description: '',
  category: '其他',
  period: 'none', // 执行周期（4.3 拆分）：驱动周期实例生成
  scope: 'personal' as string, // 'personal' or 'org_{id}'
  content: [] as { title: string; description: string; duration: number; checkItems: StepCheckItem[] }[],
  status: 'draft',
})

// 定时任务状态
const scheduleTask = reactive({
  current: null as ScheduleTaskInfo | null,
  enabled: false,
  loaded: false,
})

const scheduleForm = reactive({
  freq: 'daily',
  weekday: '1',
  monthDay: '1',
  time: '08:00',
  // 指派给组织成员（3.11）：到点为每人生成待执行任务
  assigneeIds: [] as number[],
})

const selectedPreset = ref('')

// AI 助手面板
const sopId = ref<number | undefined>(undefined)
const predicting = ref(false)

import { predictNextSteps as predictStepsApi } from '@/api/ai'

async function handleAiPredict() {
  if (!form.title) {
    ElMessage.warning('请先输入 SOP 标题，以便 AI 进行预测')
    return
  }
  predicting.value = true
  try {
    const res = await predictStepsApi({
      title: form.title,
      existingStepsJson: JSON.stringify(form.content)
    })
    if (res.code === 200) {
      const predicted = JSON.parse(res.data)
      if (Array.isArray(predicted)) {
        form.content.push(...predicted)
        ElMessage.success(`AI 已成功预测并添加了 ${predicted.length} 个步骤`)
      }
    }
  } catch (e) {
    ElMessage.error('AI 预测失败，请稍后重试')
  } finally {
    predicting.value = false
  }
}

// 步骤折叠状态
const collapsedSteps = ref(new Set<number>())
const isStepCollapsed = (index: number) => collapsedSteps.value.has(index)
const toggleStep = (index: number) => {
  if (collapsedSteps.value.has(index)) collapsedSteps.value.delete(index)
  else collapsedSteps.value.add(index)
}
const collapseAll = () => {
  form.content.forEach((_, i) => collapsedSteps.value.add(i))
}
const expandAll = () => {
  collapsedSteps.value.clear()
}

const onKeydown = (e: KeyboardEvent) => {
  // Ctrl + S: Save Draft
  if ((e.ctrlKey || e.metaKey) && e.key === 's') {
    e.preventDefault()
    handleSave('draft')
  }
  // Ctrl + Enter: Add Step
  if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
    e.preventDefault()
    addStep()
  }
}

function handleApplyAiSop(jsonStr: string) {
  try {
    const parsed = JSON.parse(jsonStr)
    if (parsed.title) form.title = parsed.title
    if (parsed.description) form.description = parsed.description
    if (parsed.category) form.category = parsed.category
    if (parsed.period) form.period = parsed.period
    if (parsed.tags) tagsInput.value = Array.isArray(parsed.tags) ? parsed.tags.join(',') : parsed.tags
    if (Array.isArray(parsed.content)) {
      form.content = parsed.content.map((s: AiStepContent) => ({
        title: s.title || '',
        description: s.description || '',
        duration: s.duration || 10,
        checkItems: normalizeCheckItems((s as Record<string, unknown>).checkItems),
      }))
    }
    ElMessage.success('AI 生成的 SOP 已应用')
  } catch {
    ElMessage.error('JSON 解析失败，请手动复制粘贴')
  }
}

const cronPresets = [
  { label: '每天早上8点', cron: '0 8 * * *' },
  { label: '每天晚上8点', cron: '0 20 * * *' },
  { label: '每周一早上9点', cron: '0 9 * * 1' },
  { label: '每月1号早上9点', cron: '0 9 1 * *' },
]

const buildCron = () => {
  const [hh] = scheduleForm.time.split(':')
  if (scheduleForm.freq === 'daily') return `0 ${hh} * * *`
  if (scheduleForm.freq === 'weekly') return `0 ${hh} * * ${scheduleForm.weekday}`
  if (scheduleForm.freq === 'monthly') return `0 ${hh} ${scheduleForm.monthDay} * *`
  return ''
}

const applyPreset = (preset: { label: string; cron: string }) => {
  selectedPreset.value = preset.label
  const parts = preset.cron.split(' ')
  const [mm, hh, , , dow] = parts
  scheduleForm.time = `${hh.padStart(2, '0')}:${mm.padStart(2, '0')}`
  if (dow !== '*') {
    scheduleForm.freq = 'weekly'
    scheduleForm.weekday = dow
  } else {
    scheduleForm.freq = 'daily'
  }
}

const onFreqChange = () => {
  selectedPreset.value = ''
}

const cronDesc = (cron: string) => {
  if (!cron) return ''
  const parts = cron.trim().split(/\s+/)
  const [mm, hh, dom, , dow] = parts
  if (dom === '*' && dow === '*') return `每天 ${hh}:${mm.padStart(2, '0')}`
  if (dom === '*' && dow !== '*') {
    const weekNames: Record<string, string> = { '1': '周一', '2': '周二', '3': '周三', '4': '周四', '5': '周五', '6': '周六', '7': '周日' }
    return `每周${weekNames[dow] || dow} ${hh}:${mm.padStart(2, '0')}`
  }
  if (dom !== '*') return `每月${dom}日 ${hh}:${mm.padStart(2, '0')}`
  return cron
}

const formatDateTime = (dt: string) => {
  if (!dt) return '-'
  return dt.replace('T', ' ').substring(0, 16)
}

const loadSchedule = async () => {
  if (currentId.value === null) return
  try {
    const res = await sopStore.getScheduleTask(currentId.value) as unknown as ApiResponse<ScheduleTaskInfo | null>
    scheduleTask.loaded = true
    if (res.code === 200 && res.data) {
      scheduleTask.current = res.data
      scheduleTask.enabled = res.data.enabled === 1
    }
  } catch (e) {
    scheduleTask.loaded = true
  }
}

const saveSchedule = async () => {
  if (currentId.value === null) return
  const cron = buildCron()
  if (!cron) {
    ElMessage.warning('请选择定时时间')
    return
  }
  try {
    await sopStore.saveScheduleTask(currentId.value, cron, scheduleForm.assigneeIds)
    ElMessage.success('定时任务保存成功')
    await loadSchedule()
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : '保存失败'
    ElMessage.error(msg)
  }
}

const resetSchedule = async () => {
  if (currentId.value === null) return
  try {
    await sopStore.deleteScheduleTask(currentId.value)
    ElMessage.success('定时任务已删除')
    scheduleTask.current = null
    scheduleTask.enabled = false
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : '删除失败'
    ElMessage.error(msg)
  }
}

const toggleSchedule = async () => {
  if (!scheduleTask.current) return
  const newEnabled = scheduleTask.current.enabled === 1 ? 0 : 1
  try {
    await sopStore.toggleScheduleTask(scheduleTask.current.id, newEnabled)
    scheduleTask.current.enabled = newEnabled
    scheduleTask.enabled = newEnabled === 1
    ElMessage.success(newEnabled ? '定时任务已启用' : '定时任务已停用')
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : '操作失败'
    ElMessage.error(msg)
  }
}

const addStep = () => {
  form.content.push({ title: '', description: '', duration: 30, checkItems: [] })
}

/** 给指定步骤添加一个检查项 */
const addCheckItem = (stepIndex: number) => {
  form.content[stepIndex].checkItems.push({ label: '', isRequired: false })
}

/** 删除步骤的某个检查项 */
const removeCheckItem = (stepIndex: number, checkIndex: number) => {
  form.content[stepIndex].checkItems.splice(checkIndex, 1)
}

const cloneStep = (index: number) => {
  const original = form.content[index]
  const copy = JSON.parse(JSON.stringify(original))
  form.content.splice(index + 1, 0, copy)
  ElMessage.success('已克隆步骤')
}

const removeStep = (index: number) => {
  form.content.splice(index, 1)
}

const handleDelete = async () => {
  const id = currentId.value
  if (id === null) return
  try {
    await ElMessageBox.confirm('确定要删除该 SOP 吗？删除后不可恢复。', '删除确认', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
    const res = await sopStore.deleteSop(id)
    if (res.code !== 200) {
      ElMessage.error(res.message || '删除失败')
      return
    }
    ElMessage.success('SOP 已删除')
    router.push('/')
  } catch (e: unknown) {
    if (e !== 'cancel') {
      const msg = e instanceof Error ? e.message : '删除失败'
      ElMessage.error(msg)
    }
  }
}

const handleSave = async (status: string) => {
  if (!form.title.trim()) {
    ElMessage.warning('请输入标题')
    return
  }
  if (saving.value) return
  saving.value = true
  try {
    const tags = tagsInput.value.split(',').map((t: string) => t.trim()).filter(Boolean)

    let targetOrgId: number | null = null
    if (form.scope.startsWith('org_')) {
      targetOrgId = Number(form.scope.replace('org_', ''))
    }

    const previousStatus = form.status
    const data = {
      ...form,
      tags,
      status: 'draft',
    }

    // 1. 保存内容。后端业务失败时 HTTP 仍为 200，必须按返回码判断
    if (currentId.value !== null) {
      const updateRes = await sopStore.updateSop(currentId.value, data)
      if (updateRes.code !== 200) {
        ElMessage.error(updateRes.message || '保存失败')
        return
      }
    } else {
      const createRes = await sopStore.createSop(data, targetOrgId)
      if (createRes.code !== 200 || !createRes.data?.id) {
        ElMessage.error(createRes.message || '创建失败')
        return
      }
      currentId.value = createRes.data.id
      // 地址栏切到编辑页，之后再次保存走更新，避免重复创建
      router.replace(`/sop/${createRes.data.id}/edit`)
    }
    const sid = currentId.value

    // 2. 以服务端状态为准：已发布的组织 SOP 被普通成员修改后会退回草稿
    const fresh = await sopStore.getSopById(sid)
    if (fresh.code === 200 && fresh.data) {
      form.status = fresh.data.status || 'draft'
    }

    // 3. 发布 / 提交审核
    if (status === 'published') {
      const publishRes = await sopStore.publishSop(sid)
      if (publishRes.code !== 200) {
        ElMessage.error(publishRes.message || '发布失败')
        return
      }
      form.status = 'published'
      ElMessage.success('发布成功')
    } else if (status === 'submit') {
      const submitRes = await sopStore.submitSopReview(sid)
      if (submitRes.code !== 200) {
        ElMessage.error(submitRes.message || '提交失败')
        return
      }
      form.status = 'pending_review'
      ElMessage.success('已提交审核')
    } else if (previousStatus === 'published' && form.status === 'draft') {
      ElMessage.info('已保存。已发布的组织 SOP 修改后会退回草稿，需重新提交审核')
    } else {
      ElMessage.success('保存成功')
    }
    if (status !== 'draft') {
      router.push('/')
    }
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    saving.value = false
  }
}

// 组织成员（定时任务指派用）
const orgMembers = ref<{ userId: number; username: string }[]>([])
const myUserId = computed(() => authStore.userInfo?.id)

async function loadOrgMembers() {
  const orgId = form.scope.startsWith('org_') ? Number(form.scope.replace('org_', '')) : null
  if (!orgId) {
    orgMembers.value = []
    return
  }
  try {
    const res = await getOrgMembers(orgId)
    if (res.code === 200) orgMembers.value = res.data
  } catch {
    orgMembers.value = []
  }
}

onMounted(async () => {
  window.addEventListener('keydown', onKeydown)
  // 确保组织列表已加载
  if (authStore.token && authStore.userOrganizations.length === 0) {
    await authStore.fetchMyOrgs()
  }

  if (currentId.value !== null) {
    const res = await sopStore.getSopById(currentId.value) as unknown as ApiResponse
    if (res.code === 200) {
      const sop = res.data as { title: string; description?: string; category?: string; period?: string; content?: string; tags?: string; id?: number; orgId?: number; status?: string }
      form.title = sop.title
      form.description = sop.description || ''
      form.category = sop.category || '其他'
      // 兼容旧数据：period 为空且 category 是周期值时继承（迁移脚本已回填，这里兜底）
      form.period = sop.period || ((['daily', 'weekly', 'monthly', 'yearly']).includes(sop.category ?? '') ? sop.category! : 'none')
      form.scope = sop.orgId ? `org_${sop.orgId}` : 'personal'
      form.content = (sop.content && sop.content !== 'null' && sop.content !== 'undefined')
        ? JSON.parse(sop.content).map((s: { checkItems?: unknown } & Record<string, unknown>) => ({
            ...s,
            checkItems: normalizeCheckItems(s.checkItems),
          }))
        : []
      tagsInput.value = (sop.tags && sop.tags !== 'null' && sop.tags !== 'undefined') ? JSON.parse(sop.tags).join(',') : ''
      sopId.value = sop.id
    form.status = sop.status || 'draft'
    }
    await loadSchedule()
    await loadOrgMembers()
  } else {
    // 新建时，如果当前处于组织空间，自动选中该组织
    if (authStore.currentOrgId) {
      form.scope = `org_${authStore.currentOrgId}`
    }
  }
})

onUnmounted(() => {
  window.removeEventListener('keydown', onKeydown)
})
</script>

<style scoped>
.editor-topbar {
  display: flex; align-items: center; justify-content: space-between;
  padding: 12px 20px; background: var(--color-bg-elevated);
  border: 1px solid var(--color-border); border-radius: var(--radius-lg);
  gap: 16px; margin-bottom: 18px;
}
.editor-body {
  display: flex;
  gap: 18px;
  align-items: flex-start;
}
.editor-outline {
  width: 210px;
  flex-shrink: 0;
  padding: 14px;
  position: sticky;
  top: 76px;
}
.outline-head {
  font-size: 11.5px; font-weight: 700; color: var(--color-text-muted);
  text-transform: uppercase; letter-spacing: 0.04em; margin-bottom: 10px;
}
.outline-list { display: flex; flex-direction: column; gap: 5px; max-height: 55vh; overflow-y: auto; }
.outline-item {
  display: flex; align-items: center; gap: 8px; padding: 6px 8px;
  border-radius: 7px; background: var(--color-bg-surface); font-size: 12.5px;
  cursor: pointer; transition: background 0.15s;
}
.outline-item:hover { background: var(--color-primary-subtle); color: var(--color-primary); }
.outline-num {
  width: 18px; height: 18px; border-radius: 50%; background: var(--color-primary);
  color: #fff; font-size: 10.5px; font-weight: 700;
  display: flex; align-items: center; justify-content: center; flex-shrink: 0;
}
.outline-title { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.btn-outline-add {
  width: 100%; height: 30px; margin-top: 10px; border-radius: 7px;
  border: 1px dashed var(--color-border-hover); background: transparent;
  color: var(--color-text-secondary); font-size: 12px; font-weight: 600;
}
.btn-outline-add:hover { border-color: var(--color-primary); color: var(--color-primary); }

.title-input {
  flex: 1; font-size: 17px; font-weight: 700; border: none; outline: none;
  background: transparent; color: var(--color-text-primary);
}
.title-input::placeholder { color: var(--color-text-muted); }
.btn-secondary {
  height: 34px; padding: 0 14px;
  background: var(--color-bg-elevated); color: var(--color-text-primary);
  border: 1px solid var(--color-border); border-radius: 8px;
  font-size: 13px; font-weight: 500; cursor: pointer;
}
.btn-secondary:hover { background: var(--color-bg-hover); }
.btn-primary {
  height: 34px; padding: 0 14px;
  background: var(--color-primary); color: #fff;
  border: none; border-radius: 8px;
  font-size: 13px; font-weight: 600; cursor: pointer;
}
.btn-primary:hover { background: var(--color-primary-hover); }
.btn-versions {
  height: 34px; padding: 0 12px;
  background: var(--color-bg-elevated); color: var(--color-primary);
  border: 1px solid var(--color-primary-border); border-radius: 8px;
  font-size: 12.5px; font-weight: 500; cursor: pointer;
}
.btn-versions:hover { background: var(--color-primary-subtle); }
.btn-delete {
  height: 34px; padding: 0 12px;
  background: var(--color-bg-elevated); color: var(--color-error);
  border: 1px solid var(--color-error-subtle); border-radius: 8px;
  font-size: 12.5px; font-weight: 500; cursor: pointer;
}
.editor-main { flex: 1; min-width: 0; }
.topbar-left { display: flex; align-items: center; gap: 12px; flex: 1; }
.topbar-right { display: flex; gap: 8px; flex-wrap: wrap; }
.btn-back {
  background: var(--color-bg-surface); border: 1px solid var(--color-border); font-size: 13px;
  color: var(--color-text-secondary); cursor: pointer; padding: 6px 12px; border-radius: 7px;
}
.btn-back:hover { color: var(--color-text-primary); }
.status-badge {
  display: inline-flex; align-items: center; padding: 0 12px;
  height: 34px; border-radius: 8px; font-size: 12.5px; font-weight: 600;
}
.status-badge.active { background: var(--color-success-subtle); color: var(--color-success); }
.status-badge.info { background: var(--color-info-subtle); color: var(--color-info); }
.status-badge.warning { background: var(--color-warning-subtle); color: var(--color-warning); }

.ai-panel-wrapper {
  width: 340px;
  flex-shrink: 0;
  position: sticky;
  top: 76px;
  max-height: calc(100vh - 96px);
  overflow-y: auto;
}
.meta-row { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 14px; }
.meta-item label, .form-group label { display: block; font-size: 12px; font-weight: 600; color: var(--color-text-secondary); margin-bottom: 5px; }
.meta-select, .meta-input, .desc-input {
  width: 100%; height: 38px; padding: 0 12px;
  border: 1px solid var(--color-border); border-radius: 8px;
  font-size: 13.5px; outline: none; box-sizing: border-box;
  background: var(--color-bg-elevated); color: var(--color-text-primary);
}
.meta-select:focus, .meta-input:focus, .desc-input:focus {
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px var(--color-primary-subtle);
}
.desc-input { height: 74px; padding: 10px 12px; resize: vertical; }
.form-group { margin-bottom: 16px; }
.steps-section {
  background: var(--color-bg-elevated); border: 1px solid var(--color-border);
  border-radius: var(--radius-lg); padding: 18px; margin-bottom: 16px;
}
.steps-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }
.header-left-side { display: flex; align-items: center; gap: 14px; }
.header-right-side { display: flex; align-items: center; gap: 10px; }
.header-actions { display: flex; gap: 8px; }
.btn-ai-predict {
  height: 32px; padding: 0 14px;
  background: linear-gradient(135deg, #4F46E5, #7C3AED); color: #fff;
  border: none; border-radius: 8px;
  font-size: 12.5px; font-weight: 600; cursor: pointer;
}
.btn-ai-predict:disabled { opacity: 0.6; cursor: not-allowed; }
.btn-link { background: none; border: none; color: var(--color-primary); font-size: 12px; cursor: pointer; padding: 0; }
.steps-header h3 { margin: 0; font-size: 15px; font-weight: 700; color: var(--color-text-primary); }
.btn-add-step {
  height: 32px; padding: 0 14px;
  background: var(--color-primary-subtle); color: var(--color-primary);
  border: none; border-radius: 8px;
  font-size: 12.5px; font-weight: 600; cursor: pointer;
}
.step-card {
  display: flex; gap: 12px; margin-bottom: 10px;
  padding: 14px; background: var(--color-bg-surface); border-radius: 10px;
  position: relative; border: 1px solid var(--color-border); transition: all 0.2s;
}
.step-card.collapsed { padding: 8px 14px; }
.step-card:hover { border-color: var(--color-primary-border); }
.drag-handle {
  display: flex; align-items: center; justify-content: center;
  width: 22px; color: var(--color-text-muted); cursor: grab; font-size: 16px; user-select: none;
}
.ghost-step { opacity: 0.5; background: var(--color-primary-subtle); border: 1px dashed var(--color-primary); }
.step-num-wrapper { display: flex; flex-direction: column; align-items: center; gap: 4px; cursor: pointer; }
.step-num {
  width: 26px; height: 26px; background: var(--color-primary); color: #fff;
  border-radius: 50%; display: flex; align-items: center; justify-content: center;
  font-size: 12.5px; font-weight: 700; flex-shrink: 0; margin-top: 4px;
}
.collapse-arrow { font-size: 10px; color: var(--color-text-muted); }
.step-card.collapsed .step-num { margin-top: 0; width: 22px; height: 22px; font-size: 11px; }
.step-content { flex: 1; min-width: 0; }
.step-title-input {
  width: 100%; height: 36px; padding: 0 10px;
  border: 1px solid var(--color-border); border-radius: 7px;
  font-size: 14px; font-weight: 600; outline: none; margin-bottom: 8px;
  background: var(--color-bg-elevated); color: var(--color-text-primary);
}
.step-desc-input {
  width: 100%; height: 60px; padding: 8px 10px;
  border: 1px solid var(--color-border); border-radius: 7px;
  font-size: 13px; outline: none; resize: vertical; margin-bottom: 8px;
  background: var(--color-bg-elevated); color: var(--color-text-primary);
}
.step-meta { display: flex; align-items: center; gap: 16px; }
.meta-field { display: flex; align-items: center; gap: 8px; }
.meta-field label { font-size: 12px; color: var(--color-text-muted); margin: 0; }
.step-duration {
  width: 80px; height: 28px; padding: 0 8px; border: 1px solid var(--color-border);
  border-radius: 6px; font-size: 13px; outline: none; background: var(--color-bg-elevated);
}
.step-actions-vertical { display: flex; flex-direction: column; gap: 6px; }
.btn-remove-step { background: none; border: none; color: var(--color-error); font-size: 15px; cursor: pointer; padding: 4px; opacity: 0.7; }
.btn-clone-step { background: none; border: none; color: var(--color-primary); font-size: 14px; cursor: pointer; padding: 4px; opacity: 0.7; }
.empty-steps { text-align: center; padding: 24px; color: var(--color-text-muted); }

/* 定时触发样式 */
.schedule-section {
  background: var(--color-bg-elevated); border: 1px solid var(--color-border);
  border-radius: var(--radius-lg); padding: 18px;
}
.schedule-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }
.schedule-header h3 { margin: 0; font-size: 15px; font-weight: 700; color: var(--color-text-primary); }
.schedule-toggle { display: flex; align-items: center; gap: 8px; }
.toggle-label { font-size: 13px; color: var(--color-text-secondary); }
.toggle-btn {
  width: 44px; height: 24px; border-radius: 12px;
  background: var(--color-border-hover); border: none; cursor: pointer; position: relative; transition: background 0.2s;
}
.toggle-btn.active { background: var(--color-success); }
.toggle-dot {
  width: 18px; height: 18px; background: #fff; border-radius: 50%;
  position: absolute; top: 3px; left: 3px; transition: left 0.2s;
}
.toggle-btn.active .toggle-dot { left: 23px; }
.schedule-info { margin-bottom: 14px; }
.schedule-info-row { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.info-label { font-size: 13px; color: var(--color-text-secondary); }
.cron-expr { background: var(--color-bg-surface); padding: 2px 8px; border-radius: 4px; font-size: 13px; color: var(--color-primary); }
.schedule-desc { font-size: 13px; color: var(--color-text-muted); }
.next-fire { font-size: 13px; color: var(--color-text-primary); }

.cron-presets { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 14px; }
.preset-label { font-size: 13px; color: var(--color-text-secondary); }
.preset-btn {
  height: 28px; padding: 0 12px; border-radius: 14px;
  background: var(--color-bg-surface); color: var(--color-text-primary); border: 1px solid var(--color-border);
  font-size: 12px; cursor: pointer;
}
.preset-btn.selected { background: var(--color-primary-subtle); border-color: var(--color-primary); color: var(--color-primary); }
.cron-builder { background: var(--color-bg-surface); border-radius: 8px; padding: 14px; margin-bottom: 14px; }
.cron-row { display: flex; gap: 12px; flex-wrap: wrap; margin-bottom: 12px; }
.cron-field { display: flex; flex-direction: column; gap: 4px; }
.cron-field label { font-size: 12px; color: var(--color-text-muted); }
.cron-select, .cron-time {
  height: 34px; padding: 0 10px; border: 1px solid var(--color-border);
  border-radius: 6px; font-size: 13px; background: var(--color-bg-elevated); outline: none;
}
.cron-preview { display: flex; align-items: center; gap: 8px; }
.preview-label { font-size: 13px; color: var(--color-text-secondary); }
.cron-preview code { background: var(--color-primary-subtle); color: var(--color-primary); padding: 2px 10px; border-radius: 4px; font-size: 13px; }
.schedule-actions, .schedule-actions-row { display: flex; gap: 8px; }
.btn-save-schedule {
  height: 34px; padding: 0 16px; background: var(--color-primary); color: #fff;
  border: none; border-radius: 8px; font-size: 13px; font-weight: 600; cursor: pointer;
}
.btn-reset-schedule {
  height: 34px; padding: 0 16px; background: var(--color-bg-elevated); color: var(--color-error);
  border: 1px solid var(--color-error); border-radius: 8px; font-size: 13px; cursor: pointer;
}

.check-items-edit { margin-top: 10px; padding: 10px 12px; background: var(--color-bg-elevated); border: 1px solid var(--color-border); border-radius: var(--radius-md); }
.check-items-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.check-items-header label { font-size: 12px; font-weight: 600; color: var(--color-text-secondary); }
.btn-add-check { background: none; border: none; color: var(--color-primary); font-size: 12px; cursor: pointer; padding: 0; }
.check-item-edit { display: flex; align-items: center; gap: 8px; margin-bottom: 6px; }
.check-input { flex: 1; height: 30px; padding: 0 10px; border: 1px solid var(--color-border); border-radius: var(--radius-sm); font-size: 13px; background: var(--color-bg-surface); }
.check-required-label { display: flex; align-items: center; gap: 4px; font-size: 12px; color: var(--color-text-secondary); white-space: nowrap; cursor: pointer; }
.check-required-label input { accent-color: var(--color-primary); }
.btn-remove-check { background: none; border: none; color: var(--color-error); font-size: 14px; cursor: pointer; padding: 0 2px; }

.schedule-assign { margin-top: 12px; }
.assign-label { display: block; font-size: 12px; font-weight: 600; color: var(--color-text-secondary); margin-bottom: 6px; }
.assign-grid { display: flex; flex-wrap: wrap; gap: 8px; }
.assign-check {
  display: inline-flex; align-items: center; gap: 5px; padding: 5px 12px;
  border: 1px solid var(--color-border); border-radius: 16px;
  font-size: 12px; cursor: pointer; background: var(--color-bg-elevated);
}
.assign-check.checked { border-color: var(--color-primary); background: var(--color-primary-subtle); }
.assign-check input { accent-color: var(--color-primary); }
.assign-empty { font-size: 12px; color: var(--color-text-muted); }

@media (max-width: 1120px) {
  .editor-outline { display: none; }
  .editor-body { flex-direction: column; }
  .ai-panel-wrapper { width: 100%; position: static; max-height: none; }
  .meta-row { grid-template-columns: repeat(2, 1fr); }
}
</style>
