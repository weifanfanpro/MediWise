<template>
  <header class="header">
    <div class="header-left">
      <div class="header-crumb">
        <span class="crumb-group">{{ currentGroup }}</span>
        <span class="crumb-sep" aria-hidden="true">/</span>
        <h1 class="page-title">{{ $route.meta.title || '工作台' }}</h1>
      </div>
    </div>

    <div class="header-right">
      <ThemeSwitch />
      <div
        class="header-user"
        role="button"
        tabindex="0"
        :aria-expanded="showDropdown"
        aria-haspopup="menu"
        @click="showDropdown = !showDropdown"
        @keydown.enter.prevent="showDropdown = !showDropdown"
        @keydown.space.prevent="showDropdown = !showDropdown"
        @keydown.escape="showDropdown = false"
      >
        <div class="user-avatar" aria-hidden="true">{{ avatarLetter }}</div>
        <div class="user-info">
          <span class="user-name">{{ appStore.username || '管理员' }}</span>
          <span class="user-role">{{ roleLabel }}</span>
        </div>
        <svg
          class="chevron"
          :class="{ open: showDropdown }"
          viewBox="0 0 20 20"
          fill="none"
          stroke="currentColor"
          stroke-width="1.8"
          stroke-linecap="round"
          stroke-linejoin="round"
          aria-hidden="true"
        >
          <path d="M6 8l4 4 4-4" />
        </svg>

        <transition name="dropdown">
          <div v-if="showDropdown" class="user-dropdown" role="menu" @click.stop>
            <div class="dropdown-header">
              <p class="dropdown-user">{{ appStore.username || '管理员' }}</p>
              <p class="dropdown-role">{{ roleLabel }}</p>
            </div>
            <button type="button" class="dropdown-item danger" role="menuitem" @click="handleLogout">
              <svg
                viewBox="0 0 20 20"
                fill="none"
                stroke="currentColor"
                stroke-width="1.75"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <path d="M8 4H5a1.5 1.5 0 00-1.5 1.5v9A1.5 1.5 0 005 16h3" />
                <path d="M12.5 13.5L16 10l-3.5-3.5M16 10H8" />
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
import { useRoute, useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'
import ThemeSwitch from './ThemeSwitch.vue'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const showDropdown = ref(false)

const routeGroupMap = {
  '/dashboard': '概览',
  '/drugs': '药事与交易',
  '/products': '药事与交易',
  '/orders': '药事与交易',
  '/points': '药事与交易',
  '/agent-knowledge': '依尼智能',
  '/agent-workflow-graph': '依尼智能',
  '/users': '服务与权限',
  '/feedback': '服务与权限',
  '/admins': '服务与权限'
}

const currentGroup = computed(() => routeGroupMap[route.path] || '工作台')

const avatarLetter = computed(() => (appStore.username || 'A').trim()[0].toUpperCase())

const roleLabel = computed(() => {
  const map = {
    super_admin: '超级管理员',
    operator: '运营管理员',
    cs: '客服管理员',
    tech: '技术管理员',
    finance: '财务管理员'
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
  height: 64px;
  padding: 0 28px;
  background: var(--bg-card);
  border-bottom: 1px solid var(--border-light);
  display: flex;
  align-items: center;
  justify-content: space-between;
  position: sticky;
  top: 0;
  z-index: 50;
  flex-shrink: 0;
}

.header-left {
  display: flex;
  align-items: center;
  min-width: 0;
}

.header-crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.crumb-group {
  font-size: 0.84rem;
  font-weight: 500;
  color: var(--text-tertiary);
  white-space: nowrap;
}

.crumb-sep {
  color: var(--border);
  font-size: 0.84rem;
}

.page-title {
  margin: 0;
  font-size: 1.05rem;
  font-weight: 600;
  color: var(--text-heading);
  letter-spacing: -0.01em;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 14px;
}

.header-user {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 5px 10px 5px 6px;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  cursor: pointer;
  user-select: none;
  transition:
    background var(--duration-fast) var(--ease-out),
    border-color var(--duration-fast) var(--ease-out);
}

.header-user:hover {
  background: var(--bg-root);
  border-color: var(--border-light);
}

.header-user:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: 2px;
}

.user-avatar {
  width: 32px;
  height: 32px;
  border-radius: var(--radius-sm);
  background: var(--primary-ghost);
  color: var(--primary-dark);
  border: 1px solid rgba(20, 130, 245, 0.16);
  display: grid;
  place-items: center;
  font-family: 'Outfit', sans-serif;
  font-size: 0.84rem;
  font-weight: 700;
}

.user-info {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}

.user-name {
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--text-heading);
}

.user-role {
  margin-top: 2px;
  font-size: 0.72rem;
  color: var(--text-tertiary);
}

.chevron {
  width: 15px;
  height: 15px;
  color: var(--text-tertiary);
  transition: transform var(--duration-fast) var(--ease-out);
}

.chevron.open {
  transform: rotate(180deg);
}

.user-dropdown {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  width: 184px;
  padding: 6px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-lg);
  background: var(--bg-card);
  box-shadow: var(--shadow-lg);
  z-index: 200;
}

.dropdown-header {
  padding: 8px 10px 9px;
  margin-bottom: 4px;
  border-bottom: 1px solid var(--border-light);
}

.dropdown-user {
  margin: 0;
  font-size: 0.85rem;
  font-weight: 600;
  color: var(--text-heading);
}

.dropdown-role {
  margin: 2px 0 0;
  font-size: 0.74rem;
  color: var(--text-tertiary);
}

.dropdown-item {
  display: flex;
  align-items: center;
  gap: 9px;
  width: 100%;
  padding: 8px 10px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  font-size: 0.84rem;
  font-weight: 500;
  text-align: left;
  transition: background var(--duration-fast) var(--ease-out), color var(--duration-fast) var(--ease-out);
}

.dropdown-item svg {
  width: 16px;
  height: 16px;
  flex-shrink: 0;
}

.dropdown-item:hover {
  background: var(--bg-muted);
  color: var(--text-heading);
}

.dropdown-item.danger {
  color: var(--danger);
}

.dropdown-item.danger:hover {
  background: rgba(217, 62, 62, 0.08);
  color: var(--text-red);
}

.dropdown-enter-active {
  transition: all 0.16s var(--ease-out);
}
.dropdown-leave-active {
  transition: all 0.12s var(--ease-out);
}
.dropdown-enter-from {
  opacity: 0;
  transform: translateY(-5px);
}
.dropdown-leave-to {
  opacity: 0;
  transform: translateY(-3px);
}
</style>
