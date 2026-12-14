<template>
  <header class="header">
    <div class="header-left">
      <h1 class="page-title">{{ $route.meta.title }}</h1>
      <span class="page-context">工作台</span>
    </div>
    <div class="header-right">
      <div class="header-user" @click="showDropdown = !showDropdown" @keydown.escape="showDropdown = false">
        <div class="user-avatar">{{ (appStore.username || 'A')[0] }}</div>
        <div class="user-info">
          <span class="user-name">{{ appStore.username }}</span>
          <span class="user-role">{{ roleLabel }}</span>
        </div>
        <svg class="chevron" :class="{ open: showDropdown }" viewBox="0 0 20 20" fill="currentColor" aria-hidden="true">
          <path fill-rule="evenodd" d="M5.293 7.293a1 1 0 011.414 0L10 10.586l3.293-3.293a1 1 0 111.414 1.414l-4 4a1 1 0 01-1.414 0l-4-4a1 1 0 010-1.414z" clip-rule="evenodd"/>
        </svg>
        <transition name="dropdown">
          <div v-if="showDropdown" class="user-dropdown" @click.stop>
            <button type="button" class="dropdown-item danger" @click="handleLogout">
              <svg viewBox="0 0 20 20" fill="currentColor" aria-hidden="true">
                <path fill-rule="evenodd" d="M3 3a1 1 0 00-1 1v12a1 1 0 102 0V4a1 1 0 00-1-1zm10.293 9.293a1 1 0 001.414 1.414l3-3a1 1 0 000-1.414l-3-3a1 1 0 10-1.414 1.414L14.586 9H7a1 1 0 100 2h7.586l-1.293 1.293z" clip-rule="evenodd"/>
              </svg>
              退出登录
            </button>
          </div>
        </transition>
      </div>
    </div>
  </header>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'

const router = useRouter()
const appStore = useAppStore()
const showDropdown = ref(false)

const roleLabel = computed(() => {
  const map = {
    ROLE_SUPER_ADMIN: '超级管理员',
    ROLE_OPERATOR: '运营管理员',
    ROLE_CS: '客服管理员',
    ROLE_TECH: '技术管理员',
    ROLE_FINANCE: '财务管理员'
  }
  return map[appStore.role] || '管理员'
})

function handleLogout() {
  showDropdown.value = false
  appStore.logout()
  router.push('/login')
}

function onDocClick(e) {
  if (!e.target.closest?.('.header-user')) showDropdown.value = false
}

onMounted(() => document.addEventListener('click', onDocClick))
onUnmounted(() => document.removeEventListener('click', onDocClick))
</script>

<style scoped>
.header {
  height: 60px;
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid var(--border-light);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 28px;
  position: sticky;
  top: 0;
  z-index: 50;
  flex-shrink: 0;
}
.header-left {
  display: flex;
  align-items: baseline;
  gap: 12px;
  min-width: 0;
}
.page-title {
  font-size: 1.15rem;
  font-weight: 700;
  color: var(--text-primary);
  letter-spacing: -0.01em;
}
.page-context {
  font-size: 0.75rem;
  color: var(--text-tertiary);
  font-weight: 500;
}

.header-right {
  display: flex;
  align-items: center;
}

.header-user {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 8px 4px 4px;
  border-radius: var(--radius-sm);
  cursor: pointer;
  transition: background var(--duration-fast);
  position: relative;
}
.header-user:hover { background: var(--bg-muted); }

.user-avatar {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  background: linear-gradient(145deg, var(--primary-light), var(--primary-dark));
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 0.85rem;
  font-weight: 600;
  box-shadow: 0 4px 12px rgba(47, 127, 209, 0.28);
}
.user-info { display: flex; flex-direction: column; gap: 0; }
.user-name { font-size: 0.85rem; font-weight: 600; color: var(--text-primary); line-height: 1.2; }
.user-role { font-size: 0.7rem; color: var(--text-tertiary); }
.chevron {
  width: 16px;
  height: 16px;
  color: var(--text-tertiary);
  transition: transform var(--duration-fast);
}
.chevron.open { transform: rotate(180deg); }

.user-dropdown {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  width: 160px;
  background: var(--bg-card);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lg);
  border: 1px solid var(--border-light);
  padding: 6px;
  z-index: 200;
}
.dropdown-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  font-size: 0.85rem;
  color: var(--text-secondary);
  transition: background var(--duration-fast), color var(--duration-fast);
  cursor: pointer;
  border: none;
  background: transparent;
  font: inherit;
  text-align: left;
}
.dropdown-item:hover { background: var(--bg-muted); color: var(--text-primary); }
.dropdown-item svg { width: 16px; height: 16px; }
.dropdown-item.danger { color: var(--danger); }
.dropdown-item.danger:hover { background: rgba(224, 69, 69, 0.08); }

.dropdown-enter-active { transition: all 0.18s var(--ease-out); }
.dropdown-leave-active { transition: all 0.12s var(--ease-out); }
.dropdown-enter-from { opacity: 0; transform: translateY(-6px); }
.dropdown-leave-to { opacity: 0; transform: translateY(-4px); }
</style>
