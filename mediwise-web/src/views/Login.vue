<template>
  <div class="login-page">
    <aside class="brand-pane">
      <div class="brand-top">
        <div class="logo-mark" aria-hidden="true">
          <svg viewBox="0 0 32 32" fill="none">
            <rect width="32" height="32" rx="8" fill="#2F7FD1"/>
            <path d="M10 16h12M16 10v12" stroke="#fff" stroke-width="2.4" stroke-linecap="round"/>
          </svg>
        </div>
        <div>
          <p class="brand-name">智药助理</p>
          <p class="brand-sub">管理端</p>
        </div>
      </div>

      <div class="brand-copy">
        <h2>药品库、订单和依尼问答，<br>在同一工作台处理。</h2>
        <p>登录后进入数据看板，再处理药品库和反馈。</p>
      </div>

      <!-- 左侧是进入后的真实工作台结构，不含业务数字，避免登录页编造数据 -->
      <div class="console" aria-hidden="true">
        <div class="console-rail">
          <p class="rail-brand">智药助理</p>
          <ul>
            <li class="on">数据看板</li>
            <li>商品管理</li>
            <li>订单管理</li>
            <li>积分管理</li>
            <li>用户管理</li>
            <li>药品库管理</li>
            <li>依尼知识库</li>
            <li>用户反馈</li>
          </ul>
        </div>
        <div class="console-main">
          <p class="console-kicker">数据看板</p>
          <p class="console-title">管理模块</p>
          <ul class="console-rows">
            <li><span>数据看板</span><span>用户、订单、商品和反馈</span></li>
            <li><span>商品管理</span><span>维护在售商品</span></li>
            <li><span>订单管理</span><span>处理订单状态</span></li>
            <li><span>积分管理</span><span>查看积分变动</span></li>
            <li><span>用户管理</span><span>查看用户资料</span></li>
            <li><span>药品库管理</span><span>维护药品资料</span></li>
            <li><span>依尼知识库</span><span>维护问答知识</span></li>
            <li><span>用户反馈</span><span>处理用户反馈</span></li>
          </ul>
        </div>
      </div>
    </aside>

    <section class="form-pane">
      <div class="form-block">
        <header class="form-head">
          <h1>登录管理端</h1>
          <p>使用管理员账号进入工作台</p>
        </header>

        <form class="login-form" novalidate @submit.prevent="handleLogin">
          <div class="form-group" :class="{ bad: fieldErrors.username, shake: shakeField === 'username' }">
            <label for="login-user">用户名</label>
            <input
              id="login-user"
              ref="userInput"
              v-model="form.username"
              type="text"
              class="form-input"
              placeholder="管理员用户名"
              autocomplete="username"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              :aria-describedby="fieldErrors.username ? 'login-user-error' : undefined"
              @input="clearField('username')"
            />
            <p v-if="fieldErrors.username" id="login-user-error" class="field-error">{{ fieldErrors.username }}</p>
          </div>

          <div class="form-group" :class="{ bad: fieldErrors.password, shake: shakeField === 'password' }">
            <label for="login-pass">密码</label>
            <div class="password-field">
              <input
                id="login-pass"
                ref="passInput"
                v-model="form.password"
                :type="showPassword ? 'text' : 'password'"
                class="form-input"
                placeholder="管理员密码"
                autocomplete="current-password"
                :aria-invalid="fieldErrors.password ? 'true' : 'false'"
                :aria-describedby="passwordDescribedBy"
                @input="clearField('password')"
                @keydown="readCaps"
                @keyup="readCaps"
                @focus="passFocused = true"
                @blur="passFocused = false"
              />
              <button
                type="button"
                class="toggle-visibility"
                :class="{ on: showPassword, blink: eyeBlink }"
                :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                :aria-pressed="showPassword"
                @click="togglePassword"
              >
                <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
                  <path class="eye-shape" d="M2.5 12s3.4-6.5 9.5-6.5S21.5 12 21.5 12s-3.4 6.5-9.5 6.5S2.5 12 2.5 12Z" />
                  <circle class="eye-pupil" cx="12" cy="12" r="2.4" />
                  <path class="eye-slash" d="M4 20 20 4" />
                </svg>
              </button>
            </div>
            <p v-if="fieldErrors.password" id="login-pass-error" class="field-error">{{ fieldErrors.password }}</p>
            <p v-else-if="capsOn && passFocused" id="login-caps" class="field-hint-line">大写锁定已打开</p>
          </div>

          <p v-if="error" class="error-msg" role="alert">{{ error }}</p>

          <button type="submit" class="login-btn" :disabled="loading">
            <span v-if="loading" class="login-spin" aria-hidden="true"></span>
            <span>{{ loading ? '正在进入工作台' : '进入工作台' }}</span>
          </button>
        </form>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAppStore } from '@/stores/app'

const router = useRouter()
const appStore = useAppStore()

const form = reactive({ username: '', password: '' })
const fieldErrors = reactive({ username: '', password: '' })
const showPassword = ref(false)
const eyeBlink = ref(false)
const loading = ref(false)
const error = ref('')
const shakeField = ref('')
const capsOn = ref(false)
const passFocused = ref(false)
const userInput = ref(null)
const passInput = ref(null)

const passwordDescribedBy = computed(() => {
  if (fieldErrors.password) return 'login-pass-error'
  if (capsOn.value && passFocused.value) return 'login-caps'
  return undefined
})

onMounted(() => {
  userInput.value?.focus()
})

function clearField(name) {
  if (fieldErrors[name]) fieldErrors[name] = ''
  if (error.value) error.value = ''
}

function readCaps(event) {
  capsOn.value = event.getModifierState?.('CapsLock') ?? false
}

function togglePassword() {
  showPassword.value = !showPassword.value
  // 密码可见：切换时眼睛眨一下，斜线随状态收回或画出
  eyeBlink.value = false
  requestAnimationFrame(() => {
    eyeBlink.value = true
    window.setTimeout(() => { eyeBlink.value = false }, 280)
  })
}

function shake(name) {
  shakeField.value = ''
  requestAnimationFrame(() => {
    shakeField.value = name
    window.setTimeout(() => {
      if (shakeField.value === name) shakeField.value = ''
    }, 420)
  })
}

async function handleLogin() {
  // 登录只在提交时校验空值；输入过程中不打断
  const username = form.username.trim()
  fieldErrors.username = username ? '' : '请填写用户名'
  fieldErrors.password = form.password ? '' : '请填写密码'

  if (fieldErrors.username || fieldErrors.password) {
    const first = fieldErrors.username ? 'username' : 'password'
    shake(first)
    await nextTick()
    ;(first === 'username' ? userInput : passInput).value?.focus()
    return
  }

  loading.value = true
  error.value = ''
  try {
    await appStore.login(username, form.password)
    router.push('/dashboard')
  } catch (e) {
    // 后端未启动时 axios 只给 Network Error，登录页改成可读说明
    error.value = e.message === 'Network Error' ? '暂时连不上服务，请稍后重试' : (e.message || '登录失败，请重试')
    shake('password')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  height: 100vh;
  display: grid;
  grid-template-columns: minmax(0, 1.12fr) minmax(400px, 0.88fr);
  background: var(--bg-root);
  overflow: auto;
}

.brand-pane {
  display: flex;
  flex-direction: column;
  gap: 28px;
  height: 100%;
  min-height: 0;
  padding: 36px 40px 32px;
  overflow: hidden;
  background: var(--bg-sidebar);
  color: var(--text-inverse);
}

.brand-top {
  display: flex;
  align-items: center;
  gap: 12px;
}

.logo-mark svg {
  width: 36px;
  height: 36px;
  display: block;
}

.brand-name {
  margin: 0;
  font-family: 'Outfit', sans-serif;
  font-size: 1.15rem;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.brand-sub {
  margin: 2px 0 0;
  font-size: 0.8rem;
  color: var(--text-sidebar);
}

.brand-copy h2 {
  margin: 0 0 10px;
  color: #fff;
  font-size: clamp(1.7rem, 2.2vw, 2.2rem);
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1.25;
}

.brand-copy p {
  margin: 0;
  max-width: 32em;
  color: #b7c7d6;
  font-size: 0.95rem;
  line-height: 1.6;
}

.console {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 156px minmax(0, 1fr);
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 16px;
  background: #09141f;
}

.console-rail {
  padding: 16px 12px;
  background: #0c1b2a;
  border-right: 1px solid rgba(255, 255, 255, 0.06);
}

.rail-brand {
  margin: 0 0 14px;
  padding: 0 8px;
  font-family: 'Outfit', sans-serif;
  font-size: 0.82rem;
  font-weight: 600;
}

.console-rail ul,
.console-rows {
  list-style: none;
}

.console-rail li {
  padding: 6px 8px;
  border-radius: 8px;
  color: var(--text-sidebar);
  font-size: 0.76rem;
}

.console-rail li.on {
  background: var(--bg-sidebar-active);
  color: #fff;
}

.console-main {
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 20px 18px 16px;
  background: #f7fbfe;
  color: var(--text-primary);
}

.console-kicker {
  margin: 0 0 4px;
  color: var(--text-tertiary);
  font-size: 0.75rem;
}

.console-title {
  margin: 0 0 12px;
  font-family: 'Outfit', sans-serif;
  font-size: 1.05rem;
  font-weight: 600;
}

.console-rows {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.console-rows li {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 0;
  padding: 0 14px;
  border: 1px solid var(--border-light);
  border-radius: 10px;
  background: #fff;
  font-size: 0.9rem;
}

.console-rows span:last-child {
  color: var(--text-tertiary);
  font-size: 0.76rem;
  text-align: right;
}

.form-pane {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 56px;
  background: var(--bg-root);
}

.form-block {
  width: min(100%, 400px);
}

.form-head {
  margin-bottom: 28px;
}

.form-head h1 {
  margin: 0 0 8px;
  font-size: 2rem;
  font-weight: 600;
  letter-spacing: -0.03em;
}

.form-head p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 0.95rem;
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.form-group label {
  font-size: 0.86rem;
  font-weight: 500;
  color: var(--text-primary);
}

.login-form .form-input {
  width: 100%;
  height: 48px;
  padding: 0 14px;
  border-radius: 10px;
  font-size: 16px;
  background: #fff;
}

.login-form .form-input:focus {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-glow);
}

.form-group.bad .form-input {
  border-color: #c03535;
}

.form-group.shake .form-input,
.form-group.shake .password-field {
  animation: field-shake 0.42s var(--ease-press);
}

.password-field {
  position: relative;
}

.password-field .form-input {
  padding-right: 52px;
}

.password-field .form-input::-ms-reveal,
.password-field .form-input::-ms-clear {
  display: none;
}

.toggle-visibility {
  position: absolute;
  right: 4px;
  top: 50%;
  width: 44px;
  height: 44px;
  transform: translateY(-50%);
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--text-secondary);
  display: grid;
  place-items: center;
}

.toggle-visibility:hover {
  color: var(--primary-dark);
  background: var(--primary-ghost);
}

.toggle-visibility:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: 1px;
}

.toggle-visibility svg {
  width: 20px;
  height: 20px;
  stroke: currentColor;
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.eye-pupil {
  fill: currentColor;
  stroke: none;
}

.eye-slash {
  stroke-dasharray: 24;
  stroke-dashoffset: 0;
  transition: stroke-dashoffset 0.28s var(--ease-press);
}

.toggle-visibility.on .eye-slash {
  stroke-dashoffset: 24;
}

.toggle-visibility.blink svg {
  animation: eye-blink 0.26s var(--ease-press);
}

.field-error,
.field-hint-line {
  margin: 0;
  font-size: 0.8rem;
  line-height: 1.4;
}

.field-error { color: #c03535; }
.field-hint-line { color: #8a5a12; }

.error-msg {
  margin: 0;
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(224, 69, 69, 0.08);
  color: #c03535;
  font-size: 0.86rem;
}

.login-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  height: 48px;
  margin-top: 4px;
  border: none;
  border-radius: 10px;
  background: var(--primary);
  color: #fff;
  font-size: 1rem;
  font-weight: 500;
  transition:
    background 150ms var(--ease-press),
    transform 150ms var(--ease-press);
}

.login-btn:hover:not(:disabled) {
  background: var(--primary-dark);
  transform: translateY(-1px);
}

.login-btn:active:not(:disabled) {
  transform: translateY(1px) scale(0.985);
}

.login-btn:focus-visible {
  outline: 2px solid var(--primary-dark);
  outline-offset: 2px;
}

.login-btn:disabled {
  opacity: 0.72;
  cursor: wait;
}

.login-spin {
  width: 14px;
  height: 14px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}

@keyframes field-shake {
  20% { transform: translateX(-6px); }
  40% { transform: translateX(5px); }
  60% { transform: translateX(-3px); }
  80% { transform: translateX(2px); }
}

@keyframes eye-blink {
  50% { transform: scaleY(0.12); }
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

@media (max-width: 980px) {
  .login-page {
    height: auto;
    min-height: 100vh;
    grid-template-columns: 1fr;
  }

  .brand-pane {
    gap: 16px;
    height: auto;
    padding: 24px 24px 20px;
    overflow: visible;
  }

  .brand-copy h2 {
    font-size: 1.45rem;
  }

  .console {
    display: none;
  }

  .form-pane {
    align-items: flex-start;
    padding: 28px 24px 40px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .form-group.shake .form-input,
  .form-group.shake .password-field,
  .toggle-visibility.blink svg,
  .login-spin {
    animation: none;
  }

  .login-btn,
  .eye-slash {
    transition: none;
  }

  .login-btn:hover:not(:disabled),
  .login-btn:active:not(:disabled) {
    transform: none;
  }
}
</style>
