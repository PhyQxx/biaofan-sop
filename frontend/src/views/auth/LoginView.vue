<template>
  <div class="login-page">
    <div class="auth-card">
      <div class="auth-logo">
        <div class="logo-icon">🚀</div>
        <h1>标帆 SOP</h1>
        <p>让每一步都有标准</p>
      </div>

      <div class="form-group">
        <label>用户名 / 手机号</label>
        <div class="input-wrap">
          <span class="input-icon">👤</span>
          <input v-model="form.phone" class="form-input" placeholder="请输入用户名或手机号" type="text" />
        </div>
      </div>

      <div class="form-group">
        <label>密码</label>
        <div class="input-wrap">
          <span class="input-icon">🔒</span>
          <input v-model="form.password" class="form-input" placeholder="请输入密码" type="password" @keyup.enter="handleLogin" />
        </div>
      </div>

      <div class="auth-links">
        <label class="checkbox-row">
          <input type="checkbox" v-model="rememberMe" />
          <span>记住我</span>
        </label>
        <button type="button" class="link-btn" @click="showForgot = true">忘记密码</button>
        <router-link to="/register">注册账号</router-link>
      </div>

      <button class="btn-primary" :disabled="loading" @click="handleLogin">
        {{ loading ? '登录中...' : '登录' }}
      </button>

      <!-- 忘记密码对话框 -->
      <div class="dialog-overlay" v-if="showForgot" @click.self="showForgot = false">
        <div class="forgot-dialog">
          <h3>重置密码</h3>
          <div class="form-group">
            <label>手机号</label>
            <input v-model="forgot.phone" class="form-input" placeholder="注册时的手机号" maxlength="11" />
          </div>
          <div class="form-group">
            <label>短信验证码</label>
            <div class="code-row">
              <input v-model="forgot.code" class="form-input" placeholder="验证码" maxlength="6" />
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
            <input v-model="forgot.newPassword" class="form-input" type="password" placeholder="输入新密码" />
          </div>
          <button class="btn-primary full" :disabled="forgotLoading" @click="handleResetPassword">
            {{ forgotLoading ? '提交中...' : '重置密码' }}
          </button>
          <p class="forgot-hint">重置成功后使用新密码登录；未接入短信网关时可在开发环境日志中查看验证码</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端登录页
 * - 用户名/手机号 + 密码登录
 * - 记住我复选框
 * - 登录成功后跳转到首页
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
  background: linear-gradient(135deg, var(--color-bg-light) 0%, var(--color-bg-light) 100%);
  position: relative;
  overflow: hidden;
}
.login-page::before {
  content: '';
  position: absolute;
  width: 500px; height: 500px;
  background: rgba(91,127,255,0.07);
  border-radius: var(--radius-full);
  top: -150px; right: -80px;
}
.login-page::after {
  content: '';
  position: absolute;
  width: 350px; height: 350px;
  background: rgba(91,127,255,0.05);
  border-radius: var(--radius-full);
  bottom: -80px; left: -40px;
}
.auth-card {
  background: var(--color-bg-light-elevated);
  border-radius: var(--radius-lg);
  box-shadow: 0 4px 12px rgba(91,127,255,0.08);
  padding: 40px;
  width: 400px;
  z-index: 1;
  position: relative;
}
.auth-logo { text-align: center; margin-bottom: 28px; }
.auth-logo .logo-icon { font-size: 40px; margin-bottom: 8px; }
.auth-logo h1 { font-size: var(--font-size-4xl); font-weight: 600; color: var(--color-text-light-primary); margin-bottom: 4px; }
.auth-logo p { font-size: var(--font-size-base); color: var(--color-text-light-secondary); }
.form-group { margin-bottom: 14px; }
.form-group label { display: block; font-size: var(--font-size-sm); font-weight: 500; color: var(--color-text-light-secondary); margin-bottom: 6px; }
.input-wrap { position: relative; }
.input-icon { position: absolute; left: 12px; top: 50%; transform: translateY(-50%); font-size: 16px; }
.form-input {
  width: 100%; height: 46px;
  padding: 0 14px 0 40px;
  border: 1.5px solid var(--color-border-light);
  border-radius: var(--radius-md);
  font-size: var(--font-size-lg);
  outline: none;
  transition: var(--transition-normal);
  box-sizing: border-box;
}
.form-input:focus {
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px rgba(91,127,255,0.10);
}
.form-input::placeholder { color: var(--color-text-light-muted); }
.auth-links { display: flex; justify-content: space-between; align-items: center; margin: 12px 0 6px; font-size: var(--font-size-sm); }
.checkbox-row { display: flex; align-items: center; gap: 6px; cursor: pointer; }
.checkbox-row input { width: 16px; height: 16px; accent-color: var(--color-primary); cursor: pointer; }
.auth-links a { color: var(--color-primary); text-decoration: none; }
.auth-links a:hover { text-decoration: underline; }
.btn-primary {
  width: 100%; height: 46px;
  background: var(--color-primary); color: white;
  border: none; border-radius: var(--radius-md);
  font-size: var(--font-size-xl); font-weight: 600;
  cursor: pointer;
  transition: var(--transition-normal);
  margin-top: 6px;
}
.btn-primary:hover { background: #7994FF; }
.btn-primary:active { background: #4A6BEE; }
.btn-primary:disabled { opacity: 0.6; cursor: not-allowed; }

.link-btn { background: none; border: none; color: var(--color-primary, #5B7FFF); font-size: 13px; cursor: pointer; padding: 0; }

/* 忘记密码对话框 */
.dialog-overlay { position: fixed; inset: 0; background: rgba(0,0,0,0.4); display: flex; align-items: center; justify-content: center; z-index: 300; }
.forgot-dialog { width: 360px; background: #fff; border-radius: 12px; padding: 24px; }
.forgot-dialog h3 { margin: 0 0 16px; font-size: 17px; color: #333; }
.code-row { display: flex; gap: 8px; }
.code-row .form-input { flex: 1; }
.btn-code { flex-shrink: 0; padding: 0 14px; border: 1.5px solid var(--color-primary, #5B7FFF); background: #fff; color: var(--color-primary, #5B7FFF); border-radius: 8px; font-size: 13px; cursor: pointer; white-space: nowrap; }
.btn-code:disabled { opacity: 0.6; cursor: default; }
.btn-primary.full { width: 100%; }
.forgot-hint { margin: 12px 0 0; font-size: 12px; color: #999; line-height: 1.6; }
</style>
