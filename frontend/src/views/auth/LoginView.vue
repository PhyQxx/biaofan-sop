<template>
  <div class="login-page">
    <div class="auth-shell">
      <!-- Left Brand Showcase -->
      <div class="auth-brand-panel">
        <div class="brand-top">
          <div class="brand-badge">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">
              <path d="M12 2L2 7l10 5 10-5-10-5z" />
              <path d="M2 17l10 5 10-5" />
              <path d="M2 12l10 5 10-5" />
            </svg>
          </div>
          <span>标帆 SOP</span>
        </div>

        <div class="brand-copy">
          <h1>让每一次标准执行<br />都有迹可循</h1>
          <p>个人私有与组织协同双轨隔离，集成 AI 智能生成、周期调度与团队游戏化激励，助力企业知识沉淀与高效落地。</p>
        </div>

        <div class="brand-footer">© 2026 标帆软件 · Enterprise SOP Platform</div>
      </div>

      <!-- Right Login Form -->
      <div class="auth-form-panel">
        <div class="auth-header">
          <h2>欢迎回来</h2>
          <p>使用用户名或手机号登录工作台</p>
        </div>

        <div class="form-group">
          <label>用户名 / 手机号</label>
          <div class="input-wrap">
            <svg class="input-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2" />
              <circle cx="12" cy="7" r="4" />
            </svg>
            <input v-model="form.phone" class="form-input" placeholder="请输入用户名或手机号" type="text" />
          </div>
        </div>

        <div class="form-group">
          <label>密码</label>
          <div class="input-wrap">
            <svg class="input-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <rect width="18" height="11" x="3" y="11" rx="2" ry="2" />
              <path d="M7 11V7a5 5 0 0 1 10 0v4" />
            </svg>
            <input v-model="form.password" class="form-input" placeholder="请输入密码" type="password" @keyup.enter="handleLogin" />
          </div>
        </div>

        <div class="auth-links">
          <label class="checkbox-row">
            <input type="checkbox" v-model="rememberMe" />
            <span>记住登录状态</span>
          </label>
          <div class="link-actions">
            <button type="button" class="link-btn" @click="showForgot = true">忘记密码</button>
            <span class="sep">·</span>
            <router-link to="/register">注册账号</router-link>
          </div>
        </div>

        <button class="btn-submit" :disabled="loading" @click="handleLogin">
          {{ loading ? '登录中...' : '立即登录' }}
        </button>
      </div>
    </div>

    <!-- 忘记密码对话框 -->
    <div class="dialog-overlay" v-if="showForgot" @click.self="showForgot = false">
      <div class="forgot-dialog">
        <div class="dialog-head">
          <h3>重置密码</h3>
          <button class="dialog-close" @click="showForgot = false">✕</button>
        </div>
        <div class="form-group">
          <label>手机号</label>
          <input v-model="forgot.phone" class="form-input plain" placeholder="注册时的手机号" maxlength="11" />
        </div>
        <div class="form-group">
          <label>短信验证码</label>
          <div class="code-row">
            <input v-model="forgot.code" class="form-input plain" placeholder="验证码" maxlength="6" />
            <button
              class="btn-code"
              :disabled="forgotSending || forgotCountdown > 0"
              @click="sendForgotCode"
            >
              {{ forgotCountdown > 0 ? `${forgotCountdown}s` : (forgotSending ? '发送中...' : '获取验证码') }}
            </button>
          </div>
        </div>
        <div class="form-group">
          <label>新密码（至少 6 位）</label>
          <input v-model="forgot.newPassword" class="form-input plain" type="password" placeholder="输入新密码" />
        </div>
        <button class="btn-submit" :disabled="forgotLoading" @click="handleResetPassword">
          {{ forgotLoading ? '提交中...' : '确认重置密码' }}
        </button>
        <p class="forgot-hint">重置成功后使用新密码登录；未接入短信网关时可在开发环境日志中查看验证码</p>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * PC 端登录页 - 左右分栏企业级认证界面
 */
import { ref, reactive, onUnmounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { sendSmsCode, resetPassword } from '@/api/auth'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const loading = ref(false)
const rememberMe = ref(false)

const form = reactive({ phone: '', password: '' })

// ---------- 忘记密码（4.6） ----------
const showForgot = ref(false)
const forgotLoading = ref(false)
const forgotSending = ref(false)
const forgotCountdown = ref(0)
let forgotTimer: ReturnType<typeof setInterval> | null = null
const forgot = reactive({ phone: '', code: '', newPassword: '' })

const isValidPhone = (phone: string) => /^1[3-9]\d{9}$/.test(phone)

async function sendForgotCode() {
  if (!isValidPhone(forgot.phone)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }
  forgotSending.value = true
  try {
    const res = await sendSmsCode(forgot.phone)
    if (res.code === 200) {
      ElMessage.success('验证码已发送')
      forgotCountdown.value = 60
      if (forgotTimer) clearInterval(forgotTimer)
      forgotTimer = setInterval(() => {
        forgotCountdown.value -= 1
        if (forgotCountdown.value <= 0 && forgotTimer) {
          clearInterval(forgotTimer)
          forgotTimer = null
        }
      }, 1000)
    } else {
      ElMessage.error(res.message || '发送失败')
    }
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '发送失败')
  } finally {
    forgotSending.value = false
  }
}

async function handleResetPassword() {
  if (!isValidPhone(forgot.phone)) return ElMessage.warning('请输入正确的手机号')
  if (!forgot.code.trim()) return ElMessage.warning('请输入验证码')
  if (forgot.newPassword.length < 6) return ElMessage.warning('新密码至少 6 位')
  forgotLoading.value = true
  try {
    const res = await resetPassword(forgot.phone, forgot.code, forgot.newPassword)
    if (res.code === 200) {
      ElMessage.success('密码已重置，请使用新密码登录')
      form.phone = forgot.phone
      form.password = ''
      showForgot.value = false
    } else {
      ElMessage.error(res.message || '重置失败')
    }
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '重置失败')
  } finally {
    forgotLoading.value = false
  }
}

onUnmounted(() => {
  if (forgotTimer) clearInterval(forgotTimer)
})

const handleLogin = async () => {
  if (!form.phone || !form.password) {
    ElMessage.warning('请填写用户名和密码')
    return
  }
  loading.value = true
  try {
    await authStore.login(form.phone, form.password)
    ElMessage.success('登录成功')
    const redirect = route.query.redirect as string
    router.push(redirect || '/')
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : '登录失败'
    ElMessage.error(msg)
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: var(--color-bg-base);
}

.auth-shell {
  width: 860px;
  max-width: 100%;
  display: grid;
  grid-template-columns: 1fr 1fr;
  background: var(--color-bg-elevated);
  border: 1px solid var(--color-border);
  border-radius: 20px;
  overflow: hidden;
  box-shadow: var(--shadow-lg);
}

.auth-brand-panel {
  background: linear-gradient(145deg, #4F46E5, #7C3AED);
  color: #fff;
  padding: 40px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.brand-top {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 18px;
  font-weight: 700;
}
.brand-badge {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background: rgba(255, 255, 255, 0.2);
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand-copy h1 {
  font-size: 26px;
  font-weight: 700;
  line-height: 1.35;
  margin-bottom: 14px;
}
.brand-copy p {
  font-size: 13.5px;
  opacity: 0.88;
  line-height: 1.65;
}
.brand-footer {
  font-size: 12px;
  opacity: 0.72;
}

.auth-form-panel {
  padding: 40px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}
.auth-header { margin-bottom: 24px; }
.auth-header h2 { font-size: 22px; font-weight: 700; color: var(--color-text-primary); margin-bottom: 4px; }
.auth-header p { font-size: 13.5px; color: var(--color-text-secondary); }

.form-group { margin-bottom: 16px; }
.form-group label {
  display: block;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--color-text-secondary);
  margin-bottom: 6px;
}
.input-wrap { position: relative; }
.input-icon {
  position: absolute;
  left: 13px;
  top: 50%;
  transform: translateY(-50%);
  color: var(--color-text-muted);
}
.form-input {
  width: 100%;
  height: 42px;
  padding: 0 14px 0 40px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  font-size: 14px;
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  outline: none;
  transition: border-color 0.15s, box-shadow 0.15s;
}
.form-input.plain { padding: 0 14px; }
.form-input:focus {
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px var(--color-primary-subtle);
  background: var(--color-bg-elevated);
}

.auth-links {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 4px 0 20px;
  font-size: 13px;
}
.checkbox-row {
  display: flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  color: var(--color-text-secondary);
}
.checkbox-row input { width: 15px; height: 15px; accent-color: var(--color-primary); }
.link-actions { display: flex; align-items: center; gap: 8px; }
.link-actions a, .link-btn {
  color: var(--color-primary);
  font-size: 13px;
  background: none;
  border: none;
  padding: 0;
  cursor: pointer;
}
.link-actions a:hover, .link-btn:hover { text-decoration: underline; }
.sep { color: var(--color-text-muted); }

.btn-submit {
  width: 100%;
  height: 42px;
  background: var(--color-primary);
  color: #fff;
  border: none;
  border-radius: var(--radius-md);
  font-size: 14.5px;
  font-weight: 600;
  transition: background 0.15s;
}
.btn-submit:hover { background: var(--color-primary-hover); }
.btn-submit:disabled { opacity: 0.6; cursor: not-allowed; }

/* Forgot Dialog */
.dialog-overlay {
  position: fixed;
  inset: 0;
  background: var(--color-bg-overlay);
  backdrop-filter: blur(4px);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 300;
}
.forgot-dialog {
  width: 380px;
  max-width: 92vw;
  background: var(--color-bg-elevated);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  padding: 24px;
  box-shadow: var(--shadow-lg);
}
.dialog-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}
.dialog-head h3 { font-size: 17px; font-weight: 700; }
.dialog-close { background: none; border: none; color: var(--color-text-muted); font-size: 16px; cursor: pointer; }
.code-row { display: flex; gap: 8px; }
.code-row .form-input { flex: 1; }
.btn-code {
  flex-shrink: 0;
  padding: 0 14px;
  border: 1px solid var(--color-primary);
  background: transparent;
  color: var(--color-primary);
  border-radius: var(--radius-md);
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
}
.btn-code:disabled { opacity: 0.5; cursor: not-allowed; }
.forgot-hint { margin: 12px 0 0; font-size: 12px; color: var(--color-text-muted); line-height: 1.5; }

@media (max-width: 768px) {
  .auth-shell { grid-template-columns: 1fr; }
  .auth-brand-panel { display: none; }
}
</style>
