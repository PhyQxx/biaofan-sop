<template>
  <section class="settings-card">
    <header>
      <h2>通知设置</h2>
      <select v-model="platform" :disabled="busy" aria-label="通知平台">
        <option value="feishu">飞书</option>
        <option value="dingtalk">钉钉</option>
      </select>
    </header>
    <el-skeleton v-if="loading" :rows="4" animated/>
    <button v-else-if="failed" class="btn-secondary" @click="load">配置加载失败，重试</button>
    <form v-else @submit.prevent="save">
      <div class="toggle" v-if="form.exists">
        <label for="enabled">启用此平台的通知</label>
        <el-switch id="enabled" v-model="form.enabled" :disabled="busy"/>
      </div>
      <fieldset :disabled="busy">
        <legend>通知类型</legend>
        <div class="choices">
          <label v-for="item in options" :key="item.key">
            <input v-model="form.types" type="checkbox" :value="item.key"/>{{ item.label }}
          </label>
        </div>
        <p>未勾选时接收全部类型。</p>
        <label for="hook">Webhook 地址</label>
        <input id="hook" v-model.trim="form.webhookUrl" type="url" placeholder="输入机器人 Webhook 地址" />
        <div class="pair">
          <input aria-label="签名密钥" type="password" autocomplete="new-password" v-model="form.secret" placeholder="签名密钥（选填）"/>
          <input aria-label="机器人名称" v-model.trim="form.botName" placeholder="机器人名称（选填）"/>
        </div>
        <label for="receipt">接收邮箱</label>
        <input id="receipt" type="email" v-model.trim="form.email" placeholder="输入邮箱地址"/>
        <p>{{ form.exists ? '此平台的 Webhook 和邮箱共用一个开关。' : '首次保存将启用通知。Webhook 和邮箱至少填写一项。' }}</p>
        <button class="btn-primary" :disabled="busy">{{ busy ? '保存中…' : '保存通知设置' }}</button>
      </fieldset>
    </form>
  </section>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/api'
import type { ApiResponse } from '@/types'

interface Config {
  enabled: boolean
  triggerConfig?: string
  webhookUrl?: string
  secret?: string
  botName?: string
  email?: string
}
const options = [
  { key: 'execution_assigned', label: '任务派发' },
  { key: 'execution_overdue', label: '任务逾期' },
  { key: 'exception_reported', label: '异常上报' },
  { key: 'sop_review_requested', label: '审核申请' },
  { key: 'schedule_triggered', label: '定时提醒' },
]
const platform = ref('feishu')
const loading = ref(false)
const failed = ref(false)
const busy = ref(false)
const drafts = reactive<Record<string, ReturnType<typeof draft>>>({})
const form = computed(() => drafts[platform.value]!)
function draft(c: Config | null) {
  let types: string[] = []
  try {
    const values = JSON.parse(c?.triggerConfig || '[]')
    if (Array.isArray(values)) types = values
  } catch { /* 兼容旧配置，默认接收全部类型 */ }
  return {
    exists: !!c, enabled: c?.enabled ?? true, types, email: c?.email || '',
    webhookUrl: c?.webhookUrl || '', secret: c?.secret || '', botName: c?.botName || ''
  }
}
let serial = 0
async function load() {
  const id = ++serial
  const key = platform.value
  failed.value = false
  loading.value = !drafts[key]
  if (!loading.value) return
  try {
    const res = await request.get<unknown, ApiResponse<Config | null>>('/notification-config', { params: {platform: key} })
    if (res.code !== 200) throw new Error(res.message)
    if (id === serial) drafts[key] = draft(res.data)
  } catch {
    if (id === serial) failed.value = true
  } finally {
    if (id === serial) loading.value = false
  }
}
watch(platform, load, { immediate: true })

async function save() {
  if (busy.value) return
  const { email, webhookUrl, secret, botName, types, enabled } = form.value
  if (enabled && !email && !webhookUrl) return ElMessage.warning('请填写 Webhook 地址或接收邮箱')
  busy.value = true
  try {
    const res = await request.post<unknown, ApiResponse<Config>>('/notification-config/save', {
      platform: platform.value, email, webhookUrl, secret, botName, triggerConfig: JSON.stringify(types)
    })
    if (res.code !== 200 || !res.data) return ElMessage.error(res.message || '保存失败')
    form.value.exists = true
    if (enabled !== res.data.enabled) {
      try {
        const toggle = await request.put<unknown, ApiResponse<Config>>('/notification-config/toggle', {platform: platform.value, enabled})
        if (toggle.code !== 200) throw new Error(toggle.message)
      } catch {
        form.value.enabled = res.data.enabled
        return ElMessage.warning('通知配置已保存，开关更新失败，请重试')
      }
    }
    ElMessage.success('通知设置已保存')
  } catch {
    ElMessage.error('无法保存通知设置，请重试')
  } finally { busy.value = false }
}
</script>
<style scoped>
.settings-card {padding:24px;min-width:0}
header,.toggle,.choices,.choices label,.pair {display:flex;align-items:center;gap:10px}
header,.toggle {justify-content:space-between;margin-bottom:18px}
h2 {font-size:20px}
fieldset {border:0;min-width:0}
legend,label {font-weight:600;color:var(--color-text-secondary)}
.choices {flex-wrap:wrap;margin-top:12px;gap:12px 18px}
.choices label {font-weight:400;cursor:pointer;gap:6px}
input[type=checkbox] {accent-color:var(--color-primary);width:16px;height:16px}
input:not([type=checkbox]),select {font:inherit;min-width:0;height:40px;border:1px solid var(--color-border);border-radius:12px;color:var(--color-text-primary);background:var(--color-bg-base);padding:0 12px}
input:not([type=checkbox]) {width:100%;margin-top:10px}
p {font-size:13px;line-height:1.6;color:var(--color-text-secondary);margin:10px 0 18px}
fieldset>label {display:block;margin-top:18px}
@media(max-width:600px){.pair{display:block}}
</style>
