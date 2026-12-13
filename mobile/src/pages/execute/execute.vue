<template>
  <view class="container marine execute-page">
    <!-- 加载中 -->
    <view v-if="loading" class="loading-state">
      <text>加载中...</text>
    </view>

    <template v-else>
      <!-- 任务头部 -->
      <view class="sop-header">
        <view class="title-row">
          <text class="title">{{ detail.sopTitle || 'SOP' }}</text>
          <text class="status-tag" :class="getStatusTagClass(detail.status)">
            {{ statusText(detail.status) }}
          </text>
        </view>
        <view class="info-row" v-if="deadlineText">
          <text class="info-item">{{ deadlineText }} 截止</text>
        </view>
        <view class="progress-row">
          <text class="progress-label">执行进度</text>
          <view class="progress-bar">
            <view class="progress-fill" :style="{ width: progressPercent + '%' }"></view>
          </view>
          <text class="progress-text">{{ doneCount }} / {{ detail.steps.length }}</text>
        </view>
        <button v-if="canCheckIn" class="locate" @click="locateStep">定位当前步骤　↓</button>
        <view class="abnormal-banner" v-if="detail.status === 'abnormal'">
          <text>⚠️ 该任务已上报异常，处理完成前暂不能继续打卡</text>
        </view>
        <view class="abnormal-banner" v-if="detail.status === 'overdue'">
          <text>⏰ 该任务已逾期</text>
          <button v-if="kind === 'instance'" class="resume-btn" @click="resumeTask">申请补做</button>
          <text v-else>，暂不能继续打卡</text>
        </view>
      </view>

      <!-- 步骤列表 -->
      <view class="steps-section">
        <view
          v-for="(step, index) in detail.steps"
          :id="'step-' + step.index"
          :key="step.index"
          class="step-item"
          :class="{
            'step-completed': step.status === 'completed',
            'step-current': step.index === currentStepIndex && canCheckIn
          }"
        >
          <!-- 步骤节点 -->
          <view class="step-node">
            <view class="node-circle">
              <text v-if="step.status === 'completed'" class="node-check">✓</text>
              <text v-else>{{ step.index }}</text>
            </view>
            <view class="node-line" v-if="index < detail.steps.length - 1"></view>
          </view>

          <!-- 步骤内容 -->
          <view class="step-content">
            <view class="step-header" @click="step.status === 'completed' && (expanded = expanded === step.index ? 0 : step.index)">
              <text class="step-title">{{ step.title }}</text>
              <text class="step-time" v-if="step.completedAt">
                {{ formatDateTime(step.completedAt, 'HH:mm') }}　{{ expanded === step.index ? '⌃' : '⌄' }}
              </text>
            </view>
            <template v-if="step.status !== 'completed' || expanded === step.index">
            <view class="step-desc" v-if="step.description">{{ step.description }}</view>

            <!-- 检查项（供执行时对照） -->
            <view class="check-list" v-if="step.checkItems && step.checkItems.length">
              <text class="check-item" v-for="(ci, ciIndex) in step.checkItems" :key="ciIndex">
                ☐ {{ checkLabel(ci) }}
              </text>
            </view>

            <!-- 当前步骤的打卡操作 -->
            <view class="step-action" v-if="step.index === currentStepIndex && canCheckIn">
              <view class="action-card">
                <view class="action-title">执行备注（选填）</view>
                <textarea
                  class="note-input"
                  v-model="stepNote"
                  placeholder="可输入执行说明或备注..."
                  maxlength="200"
                />

                <!-- 拍照：每步一张，与后端存储模型一致 -->
                <view class="photo-row">
                  <view v-if="stepPhoto" class="photo-item">
                    <image :src="stepPhoto" mode="aspectFill" class="photo-img" @click="previewPhoto(stepPhoto)"></image>
                    <view class="photo-del" @click="stepPhoto = ''">×</view>
                  </view>
                  <view class="photo-add" @click="takePhoto" v-else>
                    <text class="add-icon">+</text>
                    <text class="add-text">拍照</text>
                  </view>
                </view>

                <button
                  class="checkin-btn"
                  :disabled="checkingIn"
                  @click="handleCheckIn(step)"
                >
                  {{ checkingIn ? '提交中…' : (step.index === detail.steps.length ? '完成任务' : '完成并继续') }}
                </button>
              </view>

              <!-- 异常上报按钮 -->
              <button class="exception-btn" @click="openException(step)">
                上报异常
              </button>
            </view>

            <!-- 已完成标记 -->
            <view class="completed-tip" v-if="step.status === 'completed'">
              <text>已完成</text>
              <text v-if="step.note" class="step-note">备注：{{ step.note }}</text>
              <image
                v-if="step.imageUrl"
                :src="step.imageUrl"
                mode="aspectFill"
                class="step-photo"
                @click="previewPhoto(step.imageUrl)"
              ></image>
            </view>
            <view class="completed-tip pending-sync" v-else-if="step.status === 'pending_sync'">
              <text>📤 已离线打卡，网络恢复后自动同步</text>
            </view>
            </template>
          </view>
        </view>

        <view v-if="detail.steps.length === 0" class="empty-steps">
          <text>该 SOP 没有步骤</text>
        </view>
      </view>
    </template>

    <!-- 异常上报弹窗 -->
    <view class="modal-mask" v-if="showException" @click="showException = false">
      <view class="modal-content" @click.stop>
        <view class="modal-title">上报异常</view>
        <view class="modal-body">
          <view class="modal-step" v-if="exceptionStepIndex">异常发生在第 {{ exceptionStepIndex }} 步</view>
          <textarea
            class="exception-input"
            v-model="exceptionDesc"
            placeholder="请详细描述异常情况..."
            maxlength="500"
          />
          <view class="action-title">现场照片（最多 3 张，可选）</view>
          <view class="photo-row">
            <view v-for="(photo, pIndex) in exceptionPhotos" :key="pIndex" class="photo-item">
              <image :src="photo" mode="aspectFill" class="photo-img" @click="previewPhoto(photo)"></image>
              <view class="photo-del" @click="exceptionPhotos.splice(pIndex, 1)">×</view>
            </view>
            <view class="photo-add" @click="takeExceptionPhotos" v-if="exceptionPhotos.length < 3">
              <text class="add-icon">+</text>
              <text class="add-text">拍照</text>
            </view>
          </view>
        </view>
        <view class="modal-footer">
          <button class="cancel-btn" @click="showException = false">取消</button>
          <button class="submit-btn" :disabled="submittingException" @click="submitException">
            {{ submittingException ? '提交中...' : '提交' }}
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<script>


/**
 * 移动端执行详情页
 * 支持两类任务：
 * - executionId：执行单（派发的任务、自己发起的单次执行）
 * - instanceId：周期实例
 * 步骤按顺序打卡：备注 + 一张照片，支持离线暂存、联网后按步骤补打卡
 * 异常上报：关联到当前任务对应的执行单
 */
import api, { resolveFileUrl } from '../../api'
import { useDraftStore } from '../../store/draft'
import {
  formatDateTime,
  getStatusTagClass,
  checkNetwork
} from '../../common/utils'

const STATUS_TEXT = {
  pending: '待开始',
  in_progress: '进行中',
  completed: '已完成',
  overdue: '已逾期',
  abnormal: '异常处理中',
  cancelled: '已终止'
}

/** 判断是否为后端返回的业务错误（此时 request 已弹出提示，且不应保存为离线草稿） */
function isBusinessError(e) {
  return !!e && typeof e === 'object' && e.code !== undefined && e.code !== 200 && e.statusCode === undefined
}

export default {
  data() {
    return {
      kind: 'instance',            // instance | execution
      targetId: null,              // 实例 ID 或执行单 ID
      executionId: null,           // 当前任务对应的执行单
      sopId: null,
      expanded: 0,
      detail: { steps: [], status: '', currentStep: 1, deadline: null, sopTitle: '' },
      currentStepIndex: 1,
      stepNote: '',
      stepPhoto: '',
      checkingIn: false,
      activating: false,
      loading: true,
      loadedOnce: false,
      showException: false,
      exceptionStepIndex: null,
      exceptionDesc: '',
      exceptionPhotos: [],
      submittingException: false
    }
  },

  computed: {
    doneCount() {
      return this.detail.steps.filter(s => s.status === 'completed').length
    },
    progressPercent() {
      if (!this.detail.steps.length) return 0
      return Math.round((this.doneCount / this.detail.steps.length) * 100)
    },
    canCheckIn() {
      return this.detail.status === 'in_progress'
    },
    deadlineText() {
      const d = this.detail.deadline
      return d ? formatDateTime(d, 'MM-DD HH:mm') : ''
    }
  },

  onLoad(options) {
    if (options.executionId) {
      this.kind = 'execution'
      this.targetId = parseInt(options.executionId)
      this.loadTask()
    } else if (options.instanceId) {
      this.kind = 'instance'
      this.targetId = parseInt(options.instanceId)
      this.sopId = options.sopId ? parseInt(options.sopId) : null
      this.loadTask()
    } else {
      this.loading = false
      uni.showToast({ title: '缺少任务参数', icon: 'none' })
    }
  },

  onShow() {
    // 从草稿页同步回来后刷新步骤状态
    if (this.loadedOnce) this.loadTask(true)
  },

  methods: {
    locateStep() {
      uni.pageScrollTo({ selector: '#step-' + this.currentStepIndex, duration: 200 })
    },
    statusText(status) {
      return STATUS_TEXT[status] || status || '-'
    },

    /**
     * 加载任务：silent 为 true 时不显示整页加载态（用于刷新）
     */
    async loadTask(silent) {
      if (!silent) this.loading = true
      try {
        if (this.kind === 'execution') {
          await this.loadExecution()
        } else {
          await this.loadInstance()
        }
        if (this.detail.status === 'pending') {
          await this.activate()
        }
      } catch (e) {
        if (!silent) uni.showToast({ title: '加载失败', icon: 'none' })
      } finally {
        this.loading = false
        this.loadedOnce = true
      }
    },

    async loadExecution() {
      const res = await api.execution.detail(this.targetId)
      const data = res.data || {}
      const execution = data.execution || {}
      const sop = data.sop
      this.executionId = execution.id || this.targetId
      this.sopId = execution.sopId || (sop && sop.id)
      this.detail = {
        status: execution.status || 'pending',
        currentStep: execution.currentStep || 1,
        deadline: execution.deadline,
        sopTitle: sop ? sop.title : '',
        steps: this.parseSteps(sop && sop.content)
      }
      this.applyRecords(data.records || [])
    },

    async loadInstance() {
      const res = await api.instance.detail(this.targetId)
      const data = res.data || {}
      const inst = data.instance || {}
      const sop = data.sop
      this.executionId = data.executionId || null
      this.sopId = (sop && sop.id) || this.sopId || inst.sopId
      this.detail = {
        status: inst.status || 'pending',
        currentStep: inst.currentStep || 1,
        deadline: inst.periodEnd,
        sopTitle: sop ? sop.title : '',
        steps: this.parseSteps(sop && sop.content)
      }
      this.applyRecords(data.records || [])
    },

    parseSteps(content) {
      if (!content || content === 'null' || content === 'undefined') return []
      try {
        const raw = JSON.parse(content)
        if (!Array.isArray(raw)) return []
        return raw.map((s, i) => ({
          index: i + 1,
          title: s.title || `步骤 ${i + 1}`,
          description: s.description || '',
          // 兼容字符串与对象两种检查项格式
          checkItems: Array.isArray(s.checkItems) ? s.checkItems : [],
          status: 'pending',
          note: '',
          imageUrl: '',
          completedAt: null
        }))
      } catch (e) {
        console.warn('SOP content parse failed:', e)
        return []
      }
    },

    checkLabel(ci) {
      if (ci === null || ci === undefined) return ''
      return typeof ci === 'object' ? (ci.label || ci.text || ci.name || '') : String(ci)
    },

    /**
     * 用服务端的步骤记录标记已完成步骤，并计算当前步骤
     */
    applyRecords(records) {
      const recordMap = {}
      records.forEach(r => { recordMap[r.stepIndex] = r })

      this.detail.steps = this.detail.steps.map(s => {
        const r = recordMap[s.index]
        if (r) {
          s.status = 'completed'
          s.note = r.notes || ''
          s.imageUrl = resolveFileUrl(r.imageUrl)
          s.completedAt = r.completedAt
        }
        return s
      })

      // 本机还有未同步的离线打卡
      const draftStore = useDraftStore()
      draftStore.drafts
        .filter(d => !d.synced && this.isDraftOfTask(d))
        .forEach(d => {
          const s = this.detail.steps.find(x => x.index === d.stepIndex)
          if (s && s.status !== 'completed') s.status = 'pending_sync'
        })

      if (this.canCheckIn) {
        const total = this.detail.steps.length
        this.currentStepIndex = Math.min(Math.max(1, this.detail.currentStep || 1), Math.max(total, 1))
      } else {
        this.currentStepIndex = 0
      }
    },

    async activate() {
      if (this.activating) return
      this.activating = true
      try {
        if (this.kind === 'instance') {
          await api.instance.activate(this.targetId)
          // 激活后才有对应的执行单，异常上报与离线补打卡都依赖它
          const again = await api.instance.detail(this.targetId)
          this.executionId = (again.data && again.data.executionId) || this.executionId
        } else {
          await api.execution.activate(this.targetId)
        }
        this.detail.status = 'in_progress'
        this.detail.currentStep = 1
        this.applyRecords([])
      } catch (e) {
        console.error('激活失败:', e)
      } finally {
        this.activating = false
      }
    },

    completeStep(stepIndex, payload) {
      if (this.kind === 'instance') {
        return api.instance.completeStep(this.targetId, stepIndex, payload)
      }
      return api.execution.completeStep(this.targetId, stepIndex, payload)
    },

    async takePhoto() {
      try {
        const paths = await api.upload.chooseImages(1)
        if (paths.length) this.stepPhoto = paths[0]
      } catch (e) {
        uni.showToast({ title: '拍照失败', icon: 'none' })
      }
    },

    previewPhoto(url) {
      if (url) uni.previewImage({ urls: [url] })
    },

    /** 上传当前步骤的照片，返回服务端地址；未拍照返回空串 */
    async uploadStepPhoto() {
      if (!this.stepPhoto) return ''
      const res = await api.upload.image(this.stepPhoto)
      return (res.data && res.data.url) || ''
    },

    isDraftOfTask(d) {
      if (this.executionId && String(d.executionId || '') === String(this.executionId)) return true
      return d.kind === this.kind && String(d.targetId) === String(this.targetId)
    },

    async handleCheckIn(step) {
      if (this.checkingIn) return
      this.checkingIn = true
      const isOnline = await checkNetwork()

      if (!isOnline) {
        uni.showModal({
          title: '当前离线',
          content: '当前网络不可用，这条打卡会先保存在本机，网络恢复后自动同步。确认离线打卡？',
          confirmText: '确认离线',
          cancelText: '取消',
          success: (res) => {
            if (res.confirm) {
              this.saveOffline(step)
            }
            this.checkingIn = false
          },
          fail: () => {
            this.checkingIn = false
          }
        })
        return
      }

      try {
        // 步骤必须按顺序完成：先把本机未同步的离线打卡补上
        const draftStore = useDraftStore()
        if (draftStore.drafts.some(d => !d.synced && this.isDraftOfTask(d))) {
          await draftStore.syncAll()
          await this.loadTask(true)
          if (draftStore.drafts.some(d => !d.synced && this.isDraftOfTask(d))) {
            uni.showToast({ title: '有离线打卡尚未同步，请先到"我的-待同步草稿"处理', icon: 'none', duration: 3000 })
            return
          }
        }

        const imageUrl = await this.uploadStepPhoto()
        await this.completeStep(step.index, { notes: this.stepNote, imageUrl })

        step.status = 'completed'
        step.note = this.stepNote
        step.imageUrl = this.stepPhoto
        this.afterCheckIn(step, '打卡成功')
      } catch (e) {
        if (isBusinessError(e)) {
          // 业务拒绝（如未按顺序）：request 已提示，刷新以服务端状态为准
          await this.loadTask(true)
        } else {
          // 网络或上传失败：保存为草稿，避免数据丢失
          this.saveOffline(step)
        }
      } finally {
        this.checkingIn = false
      }
    },

    saveOffline(step) {
      const draftStore = useDraftStore()
      draftStore.addDraft({
        kind: this.kind,
        id: this.targetId,
        executionId: this.executionId,
        stepIndex: step.index,
        photoLocalPath: this.stepPhoto || '',
        note: this.stepNote
      })
      step.status = 'pending_sync'
      this.afterCheckIn(step, '已保存草稿，网络恢复后自动同步')
    },

    /** 打卡成功后的本地状态更新 */
    afterCheckIn(step, message) {
      const serverDone = this.detail.steps.every(s => s.status === 'completed')
      const allDone = serverDone || this.detail.steps.every(s => s.status !== 'pending')
      if (serverDone) {
        this.detail.status = 'completed'
      }
      this.stepNote = ''
      this.stepPhoto = ''
      const next = this.detail.steps.find(s => s.index > step.index && s.status === 'pending')
      this.currentStepIndex = next ? next.index : 0
      uni.showToast({
        title: serverDone ? '🎉 全部完成' : (allDone ? '已全部打卡，待同步' : message),
        icon: serverDone ? 'success' : 'none',
        duration: 1500
      })
      // 最后一步完成后以服务端状态为准
      if (!next) setTimeout(() => this.loadTask(true), 1200)
    },

    openException(step) {
      this.exceptionStepIndex = step ? step.index : this.currentStepIndex
      this.exceptionDesc = ''
      this.exceptionPhotos = []
      this.showException = true
    },

    async takeExceptionPhotos() {
      try {
        const paths = await api.upload.chooseImages(3 - this.exceptionPhotos.length)
        this.exceptionPhotos = this.exceptionPhotos.concat(paths)
      } catch (e) {
        uni.showToast({ title: '拍照失败', icon: 'none' })
      }
    },

    /**
     * 逾期后补做：把任务恢复为可执行状态（补做期限由服务端顺延）
     */
    resumeTask() {
      uni.showModal({
        title: '申请补做',
        content: '将把该任务恢复为可执行状态，并顺延补做期限。确定继续吗？',
        success: async (res) => {
          if (!res.confirm) return
          try {
            await api.instance.resume(this.targetId)
            uni.showToast({ title: '已恢复执行', icon: 'success' })
            await this.loadTask(true)
          } catch (e) {
            // 请求层已提示
          }
        }
      })
    },

    async submitException() {
      if (this.submittingException) return
      if (!this.exceptionDesc.trim()) {
        uni.showToast({ title: '请输入异常描述', icon: 'none' })
        return
      }
      if (!this.executionId) {
        uni.showToast({ title: '任务尚未激活，无法上报异常', icon: 'none' })
        return
      }
      this.submittingException = true
      uni.showLoading({ title: '提交中...' })
      try {
        // 先上传现场照片
        const imageUrls = []
        for (const photo of this.exceptionPhotos) {
          const res = await api.upload.image(photo)
          if (res.data && res.data.url) imageUrls.push(res.data.url)
        }
        await api.execution.reportException(this.executionId, {
          type: 'abnormal',
          description: this.exceptionDesc.trim(),
          stepIndex: this.exceptionStepIndex,
          imageUrls
        })
        this.showException = false
        this.exceptionPhotos = []
        uni.showToast({ title: '异常已上报', icon: 'success' })
        // 上报后执行单进入异常状态，处理完成前不能继续打卡
        this.detail.status = 'abnormal'
        this.currentStepIndex = 0
      } catch (e) {
        console.error('异常上报失败:', e)
      } finally {
        uni.hideLoading()
        this.submittingException = false
      }
    },

    formatDateTime,
    getStatusTagClass
  }
}
</script>

<style scoped>
.container {
  min-height: 100vh;
  background: #F5F5F5;
  padding-bottom: 150rpx;
}

.sop-header {
  background: linear-gradient(135deg, #0067DC 0%, #3191ff 100%);
  padding: 30rpx;
  color: #FFFFFF;
}

.title-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 16rpx;
}

.title {
  font-size: 36rpx;
  font-weight: bold;
  flex: 1;
  margin-right: 20rpx;
}

.status-tag {
  padding: 8rpx 20rpx;
  border-radius: 20rpx;
  font-size: 22rpx;
  background: rgba(255, 255, 255, 0.2);
}

.info-row {
  margin-bottom: 20rpx;
}

.info-item {
  font-size: 26rpx;
  opacity: 0.9;
}

.progress-row {
  display: flex;
  align-items: center;
  gap: 20rpx;
}

.progress-label {
  font-size: 24rpx;
  opacity: 0.9;
}

.progress-bar {
  flex: 1;
  height: 8rpx;
  background: rgba(255, 255, 255, 0.3);
  border-radius: 4rpx;
}

.progress-fill {
  height: 100%;
  background: #FFFFFF;
  border-radius: 4rpx;
}

.progress-text {
  font-size: 24rpx;
  opacity: 0.9;
}

.abnormal-banner {
  margin-top: 16rpx;
  padding: 12rpx 20rpx;
  background: rgba(255, 255, 255, 0.22);
  border-radius: 10rpx;
}

.abnormal-banner text {
  font-size: 24rpx;
}

.resume-btn {
  margin: 8rpx 0 0 0;
  padding: 0 28rpx;
  height: 56rpx;
  line-height: 56rpx;
  font-size: 24rpx;
  background: #FFFFFF;
  color: #0067DC;
  border-radius: 28rpx;
}

.loading-state {
  display: flex;
  justify-content: center;
  padding: 160rpx 0;
  color: #999999;
  font-size: 28rpx;
}

.steps-section {
  padding: 30rpx;
}

.step-item {
  display: flex;
  margin-bottom: 0;
}

.step-node {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-right: 20rpx;
}

.node-circle {
  width: 56rpx;
  height: 56rpx;
  border-radius: 50%;
  background: #E5E5E5;
  color: #999;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 26rpx;
  font-weight: bold;
  flex-shrink: 0;
}

.step-current .node-circle {
  background: #0067DC;
  color: #FFFFFF;
  box-shadow: 0 4rpx 12rpx rgba(74, 144, 226, 0.4);
}

.step-completed .node-circle {
  background: #52C41A;
  color: #FFFFFF;
}

.node-check {
  font-size: 28rpx;
}

.node-line {
  width: 4rpx;
  flex: 1;
  min-height: 80rpx;
  background: #E5E5E5;
  margin: 8rpx 0;
}

.step-completed .node-line {
  background: #52C41A;
}

.step-content {
  flex: 1;
  background: #FFFFFF;
  border-radius: 12rpx;
  padding: 24rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.05);
}

.step-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12rpx;
}

.step-title {
  font-size: 30rpx;
  font-weight: bold;
  color: #333;
}

.step-time {
  font-size: 24rpx;
  color: #999;
}

.step-desc {
  font-size: 26rpx;
  color: #666;
  line-height: 1.6;
  margin-bottom: 12rpx;
}

.check-list {
  display: flex;
  flex-direction: column;
  gap: 6rpx;
  margin-bottom: 12rpx;
  padding: 12rpx 16rpx;
  background: #F5F8FF;
  border-radius: 8rpx;
}

.check-item {
  font-size: 24rpx;
  color: #4A6A8A;
}

.step-action {
  margin-top: 16rpx;
}

.action-card {
  background: #F8FAFD;
  border-radius: 12rpx;
  padding: 20rpx;
  border: 1rpx solid #E3ECF7;
}

.action-title {
  font-size: 26rpx;
  color: #666;
  margin-bottom: 12rpx;
}

.note-input {
  width: 100%;
  min-height: 120rpx;
  box-sizing: border-box;
  background: #FFFFFF;
  border: 1rpx solid #E5E5E5;
  border-radius: 8rpx;
  padding: 16rpx;
  font-size: 26rpx;
}

.photo-row {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  margin: 16rpx 0;
}

.photo-item {
  position: relative;
  width: 140rpx;
  height: 140rpx;
}

.photo-img {
  width: 100%;
  height: 100%;
  border-radius: 8rpx;
}

.photo-del {
  position: absolute;
  top: -12rpx;
  right: -12rpx;
  width: 40rpx;
  height: 40rpx;
  border-radius: 50%;
  background: #FF4D4F;
  color: #FFFFFF;
  font-size: 28rpx;
  line-height: 36rpx;
  text-align: center;
}

.photo-add {
  width: 140rpx;
  height: 140rpx;
  border-radius: 8rpx;
  background: #FFFFFF;
  border: 2rpx dashed #C5D5EA;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}

.add-icon {
  font-size: 48rpx;
  color: #0067DC;
  line-height: 1;
}

.add-text {
  font-size: 22rpx;
  color: #999;
  margin-top: 6rpx;
}

.checkin-btn {
  background: #0067DC;
  color: #FFFFFF;
  font-size: 28rpx;
  border-radius: 44rpx;
  margin-top: 8rpx;
}

.checkin-btn[disabled] {
  background: #A8CBEF;
  color: #FFFFFF;
}

.exception-btn {
  background: #FFFFFF;
  color: #FF7A45;
  font-size: 26rpx;
  border-radius: 44rpx;
  border: 1rpx solid #FFD8BF;
  margin-top: 16rpx;
}

.completed-tip {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  margin-top: 8rpx;
  font-size: 26rpx;
  color: #52C41A;
}

.completed-tip.pending-sync {
  color: #FA8C16;
}

.step-note {
  font-size: 24rpx;
  color: #666;
}

.step-photo {
  width: 140rpx;
  height: 140rpx;
  border-radius: 8rpx;
  margin-top: 8rpx;
}

.empty-steps {
  text-align: center;
  padding: 80rpx 0;
  color: #999999;
  font-size: 28rpx;
}

.modal-mask {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 999;
}

.modal-content {
  width: 620rpx;
  background: #FFFFFF;
  border-radius: 16rpx;
  padding: 30rpx;
}

.modal-title {
  font-size: 32rpx;
  font-weight: bold;
  color: #333;
  margin-bottom: 20rpx;
}

.modal-body {
  margin-bottom: 24rpx;
}

.modal-step {
  font-size: 24rpx;
  color: #999;
  margin-bottom: 12rpx;
}

.exception-input {
  width: 100%;
  min-height: 200rpx;
  box-sizing: border-box;
  background: #F5F5F5;
  border-radius: 8rpx;
  padding: 16rpx;
  font-size: 26rpx;
}

.modal-footer {
  display: flex;
  gap: 20rpx;
}

.cancel-btn, .submit-btn {
  flex: 1;
  font-size: 28rpx;
  border-radius: 44rpx;
}

.cancel-btn {
  background: #F5F5F5;
  color: #666;
}

.submit-btn {
  background: #0067DC;
  color: #FFFFFF;
}

.submit-btn[disabled] {
  background: #A8CBEF;
  color: #FFFFFF;
}
</style>
