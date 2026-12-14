<template>
  <div class="login-page">
    <div class="login-stage">
      <aside class="brand-pane" aria-hidden="true">
        <div class="brand-glow"></div>
        <div class="scene" style="perspective: 900px">
          <div class="layer layer-back"></div>
          <div class="layer layer-mid">
            <div class="capsule"></div>
            <div class="capsule capsule-b"></div>
          </div>
          <div class="layer layer-front">
            <div class="float-card card-a">
              <span class="fc-label">药品库</span>
              <span class="fc-val">就绪</span>
            </div>
            <div class="float-card card-b">
              <span class="fc-label">依尼问答</span>
              <span class="fc-val">在线</span>
            </div>
            <div class="cross">
              <span></span><span></span>
            </div>
          </div>
        </div>
        <div class="brand-copy">
          <p class="brand-name">智药助理</p>
          <p class="brand-tag">医用后台 · 清晰可控</p>
        </div>
      </aside>

      <section class="form-pane">
        <div class="form-card">
          <header class="form-head">
            <h1>登录管理端</h1>
            <p>使用管理员账号进入工作台</p>
          </header>
          <form class="login-form" @submit.prevent="handleLogin">
            <div class="form-group">
              <label for="login-user">用户名</label>
              <input
                id="login-user"
                v-model="form.username"
                type="text"
                class="form-input"
                placeholder="请输入用户名"
                autocomplete="username"
              />
            </div>
            <div class="form-group">
              <label for="login-pass">密码</label>
              <input
                id="login-pass"
                v-model="form.password"
                type="password"
                class="form-input"
                placeholder="请输入密码"
                autocomplete="current-password"
              />
            </div>
            <p v-if="error" class="error-msg" role="alert">{{ error }}</p>
            <button type="submit" class="btn btn-primary login-btn" :disabled="loading">
              {{ loading ? '登录中…' : '登录' }}
            </button>
          </form>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAppStore } from '@/stores/app'

const router = useRouter()
const appStore = useAppStore()

const form = reactive({ username: '', password: '' })
const loading = ref(false)
const error = ref('')

async function handleLogin() {
  if (!form.username || !form.password) {
    error.value = '请输入用户名和密码'
    return
  }
  loading.value = true
  error.value = ''
  try {
    await appStore.login(form.username, form.password)
    router.push('/dashboard')
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: stretch;
  background: var(--bg-root);
}

.login-stage {
  display: grid;
  grid-template-columns: 1.05fr 0.95fr;
  width: 100%;
  min-height: 100vh;
}

.brand-pane {
  position: relative;
  overflow: hidden;
  background:
    radial-gradient(ellipse 80% 60% at 20% 30%, rgba(91, 163, 224, 0.35), transparent 55%),
    radial-gradient(ellipse 60% 50% at 80% 70%, rgba(31, 168, 154, 0.18), transparent 50%),
    linear-gradient(155deg, #0C1B2A 0%, #14324F 48%, #1B5FA8 100%);
  color: #fff;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  padding: 48px;
}

.brand-glow {
  position: absolute;
  inset: -20%;
  background: radial-gradient(circle at 40% 40%, rgba(255,255,255,0.08), transparent 45%);
  pointer-events: none;
}

.scene {
  position: absolute;
  inset: 8% 8% 28%;
  transform-style: preserve-3d;
}

.layer {
  position: absolute;
  inset: 0;
  transform-style: preserve-3d;
}

.layer-back {
  background:
    linear-gradient(135deg, rgba(255,255,255,0.06), transparent 60%);
  border: 1px solid rgba(255,255,255,0.08);
  border-radius: 24px;
  transform: translateZ(-40px) rotateX(8deg) rotateY(-12deg);
  box-shadow: 0 30px 60px rgba(0,0,0,0.25);
}

.layer-mid {
  transform: translateZ(20px) rotateX(6deg) rotateY(-10deg);
}

.capsule {
  position: absolute;
  width: 120px;
  height: 44px;
  border-radius: 999px;
  background: linear-gradient(180deg, #E8F4FC 0%, #A8D0F0 45%, #5BA3E0 100%);
  box-shadow:
    0 18px 36px rgba(0,0,0,0.28),
    inset 0 2px 4px rgba(255,255,255,0.65),
    inset 0 -4px 8px rgba(27, 95, 168, 0.25);
  top: 28%;
  left: 18%;
  transform: rotate(-28deg) translateZ(30px);
}
.capsule::after {
  content: '';
  position: absolute;
  left: 46%;
  top: 8%;
  bottom: 8%;
  width: 2px;
  background: rgba(15, 36, 56, 0.12);
}
.capsule-b {
  width: 88px;
  height: 34px;
  top: 52%;
  left: 48%;
  transform: rotate(18deg) translateZ(48px);
  background: linear-gradient(180deg, #D9F5F1 0%, #7FD4CA 50%, #1FA89A 100%);
  opacity: 0.95;
}

.layer-front {
  transform: translateZ(60px) rotateX(4deg) rotateY(-8deg);
}

.float-card {
  position: absolute;
  padding: 12px 16px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.22);
  backdrop-filter: blur(10px);
  box-shadow: 0 16px 32px rgba(0,0,0,0.22);
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 110px;
}
.fc-label { font-size: 0.72rem; opacity: 0.75; }
.fc-val { font-family: 'Outfit', sans-serif; font-weight: 700; font-size: 1rem; }
.card-a { top: 18%; right: 14%; transform: translateZ(20px); }
.card-b { bottom: 22%; left: 12%; transform: translateZ(36px); }

.cross {
  position: absolute;
  right: 22%;
  bottom: 34%;
  width: 56px;
  height: 56px;
  transform: translateZ(50px) rotateY(-18deg);
}
.cross span {
  position: absolute;
  background: linear-gradient(180deg, #fff, #B8D9F5);
  border-radius: 6px;
  box-shadow: 0 8px 18px rgba(0,0,0,0.2);
}
.cross span:first-child {
  left: 50%;
  top: 0;
  width: 14px;
  height: 100%;
  transform: translateX(-50%);
}
.cross span:last-child {
  top: 50%;
  left: 0;
  height: 14px;
  width: 100%;
  transform: translateY(-50%);
}

.brand-copy {
  position: relative;
  z-index: 2;
}
.brand-name {
  font-family: 'Outfit', sans-serif;
  font-size: 2rem;
  font-weight: 700;
  letter-spacing: 0.02em;
  margin: 0 0 6px;
}
.brand-tag {
  margin: 0;
  font-size: 0.92rem;
  opacity: 0.72;
}

.form-pane {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 28px;
  background:
    linear-gradient(180deg, #F7FBFE 0%, #EEF5FB 100%);
}

.form-card {
  width: 100%;
  max-width: 380px;
  background: #fff;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-xl);
  padding: 36px 32px;
  box-shadow: var(--shadow-lg);
}

.form-head {
  margin-bottom: 28px;
}
.form-head h1 {
  font-size: 1.45rem;
  font-weight: 700;
  margin: 0 0 6px;
}
.form-head p {
  margin: 0;
  font-size: 0.88rem;
  color: var(--text-tertiary);
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.login-form .form-input {
  padding: 11px 14px;
  font-size: 0.92rem;
}

.error-msg {
  margin: 0;
  padding: 8px 12px;
  background: rgba(224, 69, 69, 0.08);
  color: #C03535;
  border-radius: 8px;
  font-size: 0.84rem;
}

.login-btn {
  width: 100%;
  padding: 12px;
  font-size: 0.95rem;
  margin-top: 4px;
}

@media (max-width: 900px) {
  .login-stage { grid-template-columns: 1fr; }
  .brand-pane {
    min-height: 220px;
    padding: 28px 24px;
    justify-content: flex-end;
  }
  .scene { display: none; }
  .brand-name { font-size: 1.5rem; }
}
</style>
