<template>
  <main class="login-shell">
    <ThemeSwitch class="login-theme-switch" />
    <!-- 左栏：临床白 + 极淡冰蓝结构面，确立品牌气质与真实业务域 -->
    <section class="brand-stage" aria-label="智药助理系统概览">
      <div class="brand-stage__inner">
        <header class="brand-header">
          <BrandLogo size="md" />
          <span class="env-badge">管理工作台</span>
        </header>

        <div class="brand-statement">
          <p class="statement-kicker">PHARMACY OPERATIONS CONSOLE</p>
          <h1>药品库、订单履约与依尼问答，<br />在同一工作台协同处理。</h1>
          <p class="statement-desc">
            面向药事运营与审核团队的内部管理系统，统一维护标准药品资料、在售商品、用户订单及知识库工作流。
          </p>
        </div>

        <!-- 真实业务域结构卡片：不含编造的假统计数字，清晰传达登录后可处理的四类核心事务 -->
        <div class="domain-grid" aria-hidden="true">
          <article class="domain-card">
            <div class="domain-card__head">
              <span class="domain-dot domain-dot--blue"></span>
              <span class="domain-code">01 · 药事资料</span>
            </div>
            <h2>药品库与商品维护</h2>
            <p>标准药品说明书、通用名检索、在售商品上下架与规格管理。</p>
          </article>

          <article class="domain-card">
            <div class="domain-card__head">
              <span class="domain-dot domain-dot--mint"></span>
              <span class="domain-code">02 · 履约与账务</span>
            </div>
            <h2>订单流转与积分台账</h2>
            <p>订单状态核验、发货处理、用户积分变动记录与异常排查。</p>
          </article>

          <article class="domain-card">
            <div class="domain-card__head">
              <span class="domain-dot domain-dot--blue"></span>
              <span class="domain-code">03 · 智能问答</span>
            </div>
            <h2>依尼知识库与工作流</h2>
            <p>问答语料维护、意图路由节点配置与线上调用指标监控。</p>
          </article>

          <article class="domain-card">
            <div class="domain-card__head">
              <span class="domain-dot domain-dot--mint"></span>
              <span class="domain-code">04 · 服务闭环</span>
            </div>
            <h2>用户档案与反馈工单</h2>
            <p>查看用户基础资料、跟进用药反馈并完成处理闭环。</p>
          </article>
        </div>

        <footer class="brand-footer">
          <span>智药助理 MediWise</span>
          <span class="brand-footer__sep" aria-hidden="true">·</span>
          <span>内部管理端，仅限授权管理员访问</span>
        </footer>
      </div>
    </section>

    <!-- 右栏：纯白专注登录区 -->
    <section class="auth-stage" aria-label="管理员登录">
      <div class="auth-panel">
        <div class="auth-mobile-brand">
          <BrandLogo size="sm" />
        </div>

        <header class="auth-head">
          <h2>登录工作台</h2>
          <p>请输入管理员账号与密码</p>
        </header>

        <form class="auth-form" novalidate @submit.prevent="handleLogin">
          <div class="field" :class="{ bad: fieldErrors.username, shake: shakeField === 'username' }">
            <label for="login-user">管理员账号</label>
            <input
              id="login-user"
              ref="userInput"
              v-model="form.username"
              type="text"
              class="field-input"
              placeholder="请输入用户名"
              autocomplete="username"
              :aria-invalid="fieldErrors.username ? 'true' : 'false'"
              :aria-describedby="fieldErrors.username ? 'login-user-error' : undefined"
              @input="clearField('username')"
            />
            <p v-if="fieldErrors.username" id="login-user-error" class="field-error">
              {{ fieldErrors.username }}
            </p>
          </div>

          <div class="field" :class="{ bad: fieldErrors.password, shake: shakeField === 'password' }">
            <label for="login-pass">登录密码</label>
            <div class="password-wrap">
              <input
                id="login-pass"
                ref="passInput"
                v-model="form.password"
                :type="showPassword ? 'text' : 'password'"
                class="field-input"
                placeholder="请输入密码"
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
            <p v-if="fieldErrors.password" id="login-pass-error" class="field-error">
              {{ fieldErrors.password }}
            </p>
            <p v-else-if="capsOn && passFocused" id="login-caps" class="field-hint">
              大写锁定（Caps Lock）已开启
            </p>
          </div>

          <p v-if="error" class="auth-alert" role="alert">{{ error }}</p>

          <button type="submit" class="submit-btn" :disabled="loading">
            <span v-if="loading" class="submit-spin" aria-hidden="true"></span>
            <span>{{ loading ? '正在验证身份…' : '进入工作台' }}</span>
          </button>
        </form>

        <p class="auth-footnote">
          忘记密码或需要开通权限，请联系系统管理员处理。
        </p>
      </div>
    </section>
  </main>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAppStore } from '@/stores/app'
import BrandLogo from '@/components/BrandLogo.vue'
import ThemeSwitch from '@/components/ThemeSwitch.vue'
import { ERROR_MESSAGES, toErrorMessage } from '@/utils/errorMessage'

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
  eyeBlink.value = false
  requestAnimationFrame(() => {
    eyeBlink.value = true
    window.setTimeout(() => {
      eyeBlink.value = false
    }, 280)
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
  // 提交时统一校验空值，输入过程中不打断用户
  const username = form.username.trim()
  fieldErrors.username = username ? '' : '请填写管理员账号'
  fieldErrors.password = form.password ? '' : '请填写登录密码'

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
    error.value = toErrorMessage(e, ERROR_MESSAGES.LOGIN_FAILED)
    shake('password')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-shell {
  position: relative;
  min-height: 100vh;
  height: 100vh;
  display: grid;
  grid-template-columns: minmax(0, 1.12fr) minmax(420px, 0.88fr);
  background: var(--bg-card);
  overflow: auto;
}

.login-theme-switch {
  position: fixed;
  top: 24px;
  right: 28px;
  z-index: 20;
  box-shadow: var(--shadow-sm);
}

/* ─── 左栏：临床冰蓝画布 ─── */
.brand-stage {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 40px 56px 32px;
  background-color: var(--bg-root);
  background-image:
    radial-gradient(circle at 12% 10%, rgba(20, 130, 245, 0.08) 0%, transparent 44%),
    radial-gradient(circle at 88% 92%, rgba(23, 184, 151, 0.07) 0%, transparent 42%);
  border-right: 1px solid var(--border-light);
}

.brand-stage__inner {
  width: min(100%, 620px);
  height: 100%;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 28px;
  animation: stage-enter 0.42s var(--ease-out) both;
}

.brand-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.env-badge {
  display: inline-flex;
  align-items: center;
  height: 28px;
  padding: 0 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius-full);
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.78rem;
  font-weight: 500;
  letter-spacing: 0.02em;
}

.brand-statement {
  margin-top: 4px;
}

.statement-kicker {
  margin: 0 0 12px;
  font-family: 'Outfit', sans-serif;
  font-size: 0.74rem;
  font-weight: 600;
  letter-spacing: 0.12em;
  color: var(--primary);
}

.brand-statement h1 {
  margin: 0 0 14px;
  color: var(--text-heading);
  font-size: clamp(1.65rem, 2.25vw, 2.15rem);
  font-weight: 700;
  line-height: 1.28;
  letter-spacing: -0.02em;
}

.statement-desc {
  margin: 0;
  max-width: 38em;
  color: var(--text-secondary);
  font-size: 0.94rem;
  line-height: 1.65;
}

/* 真实业务域 2x2 网格 */
.domain-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.domain-card {
  padding: 18px 20px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-lg);
  background: var(--bg-card);
  box-shadow: var(--shadow-sm);
  transition:
    border-color var(--duration-fast) var(--ease-out),
    transform var(--duration-fast) var(--ease-out);
}

.domain-card:hover {
  border-color: var(--border);
  transform: translateY(-2px);
}

.domain-card__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.domain-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.domain-dot--blue {
  background: var(--primary);
}

.domain-dot--mint {
  background: var(--accent);
}

.domain-code {
  font-family: 'Outfit', 'PingFang SC', sans-serif;
  font-size: 0.74rem;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: var(--text-tertiary);
}

.domain-card h2 {
  margin: 0 0 6px;
  font-size: 0.98rem;
  font-weight: 600;
  color: var(--text-heading);
}

.domain-card p {
  margin: 0;
  font-size: 0.83rem;
  line-height: 1.55;
  color: var(--text-secondary);
}

.brand-footer {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-top: 16px;
  border-top: 1px solid var(--border-light);
  color: var(--text-tertiary);
  font-size: 0.8rem;
}

.brand-footer__sep {
  opacity: 0.55;
}

/* ─── 右栏：纯白专注登录区 ─── */
.auth-stage {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 56px;
  background: var(--bg-card);
}

.auth-panel {
  width: min(100%, 380px);
  animation: stage-enter 0.42s var(--ease-out) 0.06s both;
}

.auth-mobile-brand {
  display: none;
  margin-bottom: 28px;
}

.auth-head {
  margin-bottom: 30px;
}

.auth-head h2 {
  margin: 0 0 8px;
  font-size: 1.75rem;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--text-heading);
}

.auth-head p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 0.94rem;
}

.auth-form {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.field label {
  font-size: 0.86rem;
  font-weight: 500;
  color: var(--text-heading);
}

.field-input {
  width: 100%;
  height: 46px;
  padding: 0 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  background: var(--bg-card);
  color: var(--text-heading);
  font-size: 0.98rem;
  outline: none;
  transition:
    border-color var(--duration-fast) var(--ease-out),
    box-shadow var(--duration-fast) var(--ease-out);
}

.field-input::placeholder {
  color: var(--text-tertiary);
}

.field-input:hover {
  border-color: var(--border-hover);
}

.field-input:focus {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-glow);
}

.field.bad .field-input {
  border-color: var(--danger);
}

.field.bad .field-input:focus {
  box-shadow: 0 0 0 3px rgba(217, 62, 62, 0.14);
}

.field.shake .field-input,
.field.shake .password-wrap {
  animation: field-shake 0.42s var(--ease-press);
}

.password-wrap {
  position: relative;
}

.password-wrap .field-input {
  padding-right: 48px;
}

.password-wrap .field-input::-ms-reveal,
.password-wrap .field-input::-ms-clear {
  display: none;
}

.toggle-visibility {
  position: absolute;
  right: 3px;
  top: 50%;
  width: 40px;
  height: 40px;
  transform: translateY(-50%);
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--text-tertiary);
  display: grid;
  place-items: center;
  transition:
    color var(--duration-fast) var(--ease-out),
    background var(--duration-fast) var(--ease-out);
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
  width: 19px;
  height: 19px;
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
.field-hint {
  margin: 0;
  font-size: 0.8rem;
  line-height: 1.4;
}

.field-error {
  color: var(--danger);
}

.field-hint {
  color: var(--text-amber);
}

.auth-alert {
  margin: 0;
  padding: 11px 14px;
  border: 1px solid rgba(217, 62, 62, 0.22);
  border-radius: var(--radius-md);
  background: rgba(217, 62, 62, 0.06);
  color: var(--text-red);
  font-size: 0.86rem;
  line-height: 1.45;
}

.submit-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  height: 46px;
  margin-top: 4px;
  border: none;
  border-radius: var(--radius-md);
  background: var(--primary-btn-bg);
  color: #ffffff;
  font-size: 0.98rem;
  font-weight: 600;
  letter-spacing: 0.01em;
  box-shadow: 0 4px 12px rgba(20, 130, 245, 0.22);
  transition:
    background var(--duration-fast) var(--ease-press),
    box-shadow var(--duration-fast) var(--ease-press),
    transform var(--duration-fast) var(--ease-press);
}

.submit-btn:hover:not(:disabled) {
  background: var(--primary-hover-bg);
  box-shadow: 0 6px 16px rgba(14, 102, 200, 0.28);
  transform: translateY(-1px);
}

.submit-btn:active:not(:disabled) {
  transform: translateY(1px) scale(0.99);
}

.submit-btn:focus-visible {
  outline: 2px solid var(--primary-dark);
  outline-offset: 2px;
}

.submit-btn:disabled {
  opacity: 0.72;
  cursor: wait;
}

.submit-spin {
  width: 15px;
  height: 15px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: #ffffff;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}

.auth-footnote {
  margin: 24px 0 0;
  padding-top: 18px;
  border-top: 1px solid var(--border-light);
  color: var(--text-tertiary);
  font-size: 0.8rem;
  line-height: 1.5;
}

@keyframes stage-enter {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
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

@media (max-width: 1024px) {
  .login-shell {
    height: auto;
    min-height: 100vh;
    grid-template-columns: 1fr;
  }

  .brand-stage {
    display: none;
  }

  .auth-stage {
    min-height: 100vh;
    padding: 36px 24px;
    background: var(--bg-root);
  }

  .auth-panel {
    padding: 32px 28px;
    border: 1px solid var(--border-light);
    border-radius: var(--radius-xl);
    background: var(--bg-card);
    box-shadow: var(--shadow-md);
  }

  .auth-mobile-brand {
    display: block;
  }
}

@media (prefers-reduced-motion: reduce) {
  .brand-stage__inner,
  .auth-panel,
  .field.shake .field-input,
  .field.shake .password-wrap,
  .toggle-visibility.blink svg,
  .submit-spin {
    animation: none;
  }

  .domain-card,
  .submit-btn,
  .eye-slash {
    transition: none;
  }

  .domain-card:hover,
  .submit-btn:hover:not(:disabled),
  .submit-btn:active:not(:disabled) {
    transform: none;
  }
}
</style>
