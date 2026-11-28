/**
 * 离线草稿状态管理
 * 离线打卡的步骤先存在本机（uni.setStorageSync），网络恢复后按步骤顺序逐条补打卡
 *
 * 草稿字段：
 * - kind:      instance | execution
 * - targetId:  实例 ID 或执行单 ID
 * - executionId: 对应的执行单 ID（有则优先用它补打卡）
 * - stepIndex: 步骤序号（从 1 开始）
 */
import { defineStore } from 'pinia'
import api from '../api'
import { checkNetwork } from '../common/utils'

/**
 * 读取本机草稿，并把旧格式（只有 executionId）的草稿补齐字段
 */
function loadDrafts() {
  const raw = uni.getStorageSync('localDrafts') || []
  if (!Array.isArray(raw)) return []
  return raw.map(d => {
    if (d.kind) return d
    return {
      ...d,
      kind: 'execution',
      targetId: d.executionId,
      note: d.note || '',
      retryCount: d.retryCount || 0
    }
  })
}

function draftGroupKey(d) {
  return `${d.kind}:${d.targetId}`
}

export const useDraftStore = defineStore('draft', {
  state: () => ({
    drafts: loadDrafts()
  }),

  getters: {
    hasPendingDrafts: (state) => state.drafts.some(d => !d.synced),
    pendingCount: (state) => state.drafts.filter(d => !d.synced).length
  },

  actions: {
    /**
     * 保存一条离线打卡
     */
    addDraft({ kind, id, executionId, stepIndex, photoLocalPath, note }) {
      const draft = {
        id: this.genUUID(),
        kind,
        targetId: id,
        executionId: executionId || null,
        stepIndex,
        photoLocalPath: photoLocalPath || '',
        note: note || '',
        localTimestamp: new Date().toISOString(),
        synced: false,
        retryCount: 0
      }
      this.drafts.push(draft)
      this.save()
      return draft
    },

    /**
     * 补打一条草稿：先上传照片，再调用步骤打卡接口。
     * 服务端对重复打卡是幂等的，对未按顺序的打卡会拒绝。
     */
    async syncDraft(draft) {
      let imageUrl = ''
      if (draft.photoLocalPath) {
        const uploadRes = await api.upload.image(draft.photoLocalPath)
        imageUrl = (uploadRes.data && uploadRes.data.url) || ''
      }
      const payload = { notes: draft.note, imageUrl }
      if (draft.executionId) {
        await api.execution.completeStep(draft.executionId, draft.stepIndex, payload)
      } else if (draft.kind === 'instance') {
        await api.instance.completeStep(draft.targetId, draft.stepIndex, payload)
      } else {
        await api.execution.completeStep(draft.targetId, draft.stepIndex, payload)
      }
      draft.synced = true
    },

    /**
     * 同步全部草稿：按任务分组，组内按步骤顺序逐条补打卡；某一组遇到失败则该组停止，其余组继续
     * @return { success, failed }
     */
    async syncAll() {
      const pendingDrafts = this.drafts.filter(d => !d.synced)
      if (pendingDrafts.length === 0) return { success: 0, failed: 0 }

      if (!(await checkNetwork())) {
        console.log('[Draft] 离线状态，跳过同步')
        return { success: 0, failed: pendingDrafts.length }
      }

      const groups = {}
      pendingDrafts.forEach(d => {
        const key = draftGroupKey(d)
        if (!groups[key]) groups[key] = []
        groups[key].push(d)
      })

      let success = 0
      let failed = 0
      for (const key of Object.keys(groups)) {
        const list = groups[key].sort((a, b) => a.stepIndex - b.stepIndex)
        for (const draft of list) {
          if (!(await checkNetwork())) {
            failed += 1
            continue
          }
          try {
            await this.syncDraft(draft)
            success += 1
          } catch (e) {
            console.error('草稿同步失败:', e)
            draft.retryCount = (draft.retryCount || 0) + 1
            failed += list.filter(x => !x.synced).length
            break
          }
        }
      }

      this.save()
      if (success > 0) {
        uni.showToast({ title: `已同步 ${success} 条打卡`, icon: 'success' })
      }
      return { success, failed }
    },

    /**
     * 手动触发单条草稿同步（之前的步骤未完成时服务端会拒绝，需按顺序同步）
     */
    async syncOne(draftId) {
      const draft = this.drafts.find(d => d.id === draftId)
      if (!draft || draft.synced) return

      try {
        await this.syncDraft(draft)
        this.save()
        uni.showToast({ title: '同步成功', icon: 'success' })
      } catch (e) {
        draft.retryCount = (draft.retryCount || 0) + 1
        this.save()
        if (!(e && typeof e === 'object' && e.code !== undefined)) {
          uni.showToast({ title: '同步失败', icon: 'none' })
        }
        throw e
      }
    },

    /**
     * 删除草稿
     */
    removeDraft(draftId) {
      const index = this.drafts.findIndex(d => d.id === draftId)
      if (index > -1) {
        this.drafts.splice(index, 1)
        this.save()
      }
    },

    /**
     * 清除已同步的草稿
     */
    clearSynced() {
      this.drafts = this.drafts.filter(d => !d.synced)
      this.save()
    },

    /**
     * 保存到本地存储
     */
    save() {
      uni.setStorageSync('localDrafts', this.drafts)
    },

    /**
     * 生成 UUID
     */
    genUUID() {
      return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
        const r = Math.random() * 16 | 0
        const v = c === 'x' ? r : (r & 0x3 | 0x8)
        return v.toString(16)
      })
    }
  }
})
