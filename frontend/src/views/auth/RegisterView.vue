<template>
  <div class="register-page">
    <div class="auth-card">
      <div class="auth-logo">
        <img src="/sail.svg" alt="标帆" width="48" height="48">
        <h1>注册账号</h1>
        <p>创建标帆 SOP 账号</p>
      </div>

      <div class="form-group">
        <label>用户名</label>
        <div class="input-wrap">
          <span class="input-icon">👤</span>
          <input v-model="form.username" class="form-input" placeholder="请输入用户名" />
        </div>
      </div>

      <div class="form-group">
        <label>手机号</label>
        <div class="input-wrap">
          <span class="input-icon">📱</span>
          <input v-model="form.phone" autocomplete="tel" class="form-input" placeholder="请输入手机号" type="tel" />
        </div>
      </div>

      <div class="form-group">
        <label>验证码</label>
        <div class="code-row">
          <div class="input-wrap">
            <span class="input-icon">💬</span>
            <input v-model="form.code" class="form-input" placeholder="请输入短信验证码" type="text" maxlength="6" />
          </div>
          <button
            class="btn-code"
            :disabled="sendingCode || codeCountdown > 0"
            @click="handleSendCode"
          >
            {{ codeCountdown > 0 ? `${codeCountdown}s` : (sendingCode ? '发送中...' : '获取验证码') }}
          </button>
        </div>
      </div>

      <div class="form-group">
        <label>密码</label>
        <div class="input-wrap">
          <span class="input-icon">🔒</span>
          <input v-model="form.password" autocomplete="new-password" class="form-input" placeholder="请输入密码（至少6位）" type="password" />
        </div>
      </div>

      <label class="checkbox-row">
        <input type="checkbox" v-model="agreePolicy" />
        <span>我已阅读并同意</span>
        <a href="#">《服务协议》</a>
        <span>和</span>
        <a href="#">《隐私政策》</a>
      </label>

      <button class="btn-primary" :disabled="loading || !agreePolicy" @click="handleRegister">
        {{ loading ? '注册中...' : '注册' }}
      </button>

      <div class="mode-switch">
        已有账号？<router-link to="/login">立即登录</router-link>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">


/**
 * PC 端注册页
 * - 手机号 + 验证码注册
 * - 跳转已有账号去登录
 */
import { ref, reactive, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { sendSmsCode } from '@/api/auth'

const router = useRouter()
const authStore = useAuthStore()
const loading = ref(false)
const agreePolicy = ref(false)
const sendingCode = ref(false)
const codeCountdown = ref(0)
let countdownTimer: ReturnType<typeof setInterval> | null = null

// 后端注册必须校验短信验证码
const form = reactive({ username: '', phone: '', code: '', password: '' })

const isValidPhone = (phone: string) => /^1[3-9]\d{9}$/.test(phone)

const handleSendCode = async () => {
  if (!isValidPhone(form.phone)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }
  sendingCode.value = true
  try {
    // 发送过于频繁等业务提示：HTTP 仍为 200，需按返回码判断
    const res = await sendSmsCode(form.phone)
    if (res.code === 200) {
      ElMessage.success('验证码已发送')
      codeCountdown.value = 60
      if (countdownTimer) clearInterval(countdownTimer)
      countdownTimer = setInterval(() => {
        codeCountdown.value -= 1
        if (codeCountdown.value <= 0 && countdownTimer) {
          clearInterval(countdownTimer)
          countdownTimer = null
        }
      }, 1000)
    } else {
      ElMessage.error(res.message || '发送失败')
    }
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '发送失败')
  } finally {
    sendingCode.value = false
  }
}

const handleRegister = async () => {
  if (!form.username || !form.phone || !form.code || !form.password) {
    ElMessage.warning('请填写所有字段')
    return
  }
  if (!isValidPhone(form.phone)) {
    ElMessage.warning('手机号格式不正确')
    return
  }
  if (form.password.length < 6) {
    ElMessage.warning('密码至少6位')
    return
  }
  loading.value = true
  try {
    // 后端业务失败时 HTTP 仍为 200，必须按返回码判断
    const res = await authStore.register(form)
    if (res.code !== 200) {
      ElMessage.error(res.message || '注册失败')
      return
    }
    ElMessage.success('注册成功')
    router.push('/login')
  } catch (e: unknown) {
    const msg = e instanceof Error ? e.message : '注册失败'
    ElMessage.error(msg)
  } finally {
    loading.value = false
  }
}

onUnmounted(() => {
  if (countdownTimer) clearInterval(countdownTimer)
})
</script>

<style scoped>
.register-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, var(--color-bg-light) 0%, var(--color-bg-light) 100%);
  position: relative;
  overflow: hidden;
}
.register-page::before {
  content: '';
  position: absolute;
  width: 500px; height: 500px;
  background: rgba(91,127,255,0.07);
  border-radius: var(--radius-full);
  top: -150px; right: -80px;
}
.register-page::after {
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
.code-row { display: flex; gap: 8px; align-items: stretch; }
.code-row .input-wrap { flex: 1; }
.btn-code {
  flex-shrink: 0; padding: 0 14px; border: 1px solid var(--color-primary);
  background: var(--color-bg-light-elevated); color: var(--color-primary);
  border-radius: var(--radius-md); font-size: var(--font-size-sm); font-weight: 600;
  cursor: pointer; white-space: nowrap;
}
.btn-code:hover { background: var(--color-primary-subtle); }
.btn-code:disabled { opacity: 0.6; cursor: default; }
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
.checkbox-row {
  display: flex; align-items: center; flex-wrap: wrap; gap: 4px;
  margin: 12px 0 6px; font-size: var(--font-size-sm); color: var(--color-text-light-secondary);
}
.checkbox-row input { width: 16px; height: 16px; accent-color: var(--color-primary); cursor: pointer; }
.checkbox-row a { color: var(--color-primary); text-decoration: none; }
.checkbox-row a:hover { text-decoration: underline; }
.btn-primary {
  width: 100%; height: 46px;
  background: var(--color-primary); color: white;
  border: none; border-radius: var(--radius-md);
  font-size: var(--font-size-xl); font-weight: 600;
  cursor: pointer;
  transition: var(--transition-normal);
  margin-top: 4px;
}
.btn-primary:hover { background: #7994FF; }
.btn-primary:disabled { opacity: 0.6; cursor: not-allowed; }
.mode-switch { text-align: center; margin-top: 14px; font-size: var(--font-size-sm); color: var(--color-text-light-muted); }
.mode-switch a { color: var(--color-primary); text-decoration: none; }
.mode-switch a:hover { text-decoration: underline; }
</style>
