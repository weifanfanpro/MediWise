<template>
  <aside class="sidebar" :class="{ collapsed: appStore.sidebarCollapsed }">
    <div class="sidebar-logo">
      <div class="logo-mark" aria-hidden="true">
        <svg viewBox="0 0 32 32" fill="none">
          <rect width="32" height="32" rx="8" fill="url(#logoGrad)"/>
          <path d="M10 16h12M16 10v12" stroke="#fff" stroke-width="2.4" stroke-linecap="round"/>
          <defs>
            <linearGradient id="logoGrad" x1="0" y1="0" x2="32" y2="32">
              <stop stop-color="#5BA3E0"/>
              <stop offset="1" stop-color="#1B5FA8"/>
            </linearGradient>
          </defs>
        </svg>
      </div>
      <transition name="fade">
        <div v-if="!appStore.sidebarCollapsed" class="logo-copy">
          <span class="logo-text">智药助理</span>
          <span class="logo-sub">管理端</span>
        </div>
      </transition>
    </div>

    <nav class="sidebar-nav">
      <router-link
        v-for="item in navItems"
        :key="item.path"
        :to="item.path"
        class="nav-item"
        :class="{ active: $route.path === item.path }"
      >
        <div class="nav-icon" v-html="item.icon"></div>
        <transition name="fade">
          <span v-if="!appStore.sidebarCollapsed" class="nav-label">{{ item.label }}</span>
        </transition>
      </router-link>
    </nav>

    <div class="sidebar-bottom">
      <button type="button" class="nav-item collapse-btn" @click="appStore.toggleSidebar">
        <div class="nav-icon" v-html="collapseIcon"></div>
        <transition name="fade">
          <span v-if="!appStore.sidebarCollapsed" class="nav-label">收起菜单</span>
        </transition>
      </button>
    </div>
  </aside>
</template>

<script setup>
import { computed } from 'vue'
import { useAppStore } from '../stores/app'

const appStore = useAppStore()

const navItems = [
  {
    path: '/dashboard',
    label: '数据看板',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path d="M3 4a1 1 0 011-1h3a1 1 0 011 1v3a1 1 0 01-1 1H4a1 1 0 01-1-1V4zm9 0a1 1 0 011-1h3a1 1 0 011 1v3a1 1 0 01-1 1h-3a1 1 0 01-1-1V4zM3 13a1 1 0 011-1h3a1 1 0 011 1v3a1 1 0 01-1 1H4a1 1 0 01-1-1v-3zm9 0a1 1 0 011-1h3a1 1 0 011 1v3a1 1 0 01-1 1h-3a1 1 0 01-1-1v-3z"/></svg>'
  },
  {
    path: '/products',
    label: '商品管理',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M10 2a4 4 0 00-4 4v1H5a1 1 0 00-.994.89l-1 9A1 1 0 004 18h12a1 1 0 00.994-1.11l-1-9A1 1 0 0015 7h-1V6a4 4 0 00-4-4zm2 5V6a2 2 0 10-4 0v1h4zm-6 3a1 1 0 112 0 1 1 0 01-2 0zm7-1a1 1 0 100 2 1 1 0 000-2z" clip-rule="evenodd"/></svg>'
  },
  {
    path: '/orders',
    label: '订单管理',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M4 4a2 2 0 012-2h4.586A2 2 0 0112 2.586L15.414 6A2 2 0 0116 7.414V16a2 2 0 01-2 2H6a2 2 0 01-2-2V4zm2 6a1 1 0 011-1h6a1 1 0 110 2H7a1 1 0 01-1-1zm1 3a1 1 0 100 2h6a1 1 0 100-2H7z" clip-rule="evenodd"/></svg>'
  },
  {
    path: '/points',
    label: '积分管理',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path d="M9.049 2.927c.3-.921 1.603-.921 1.902 0l1.07 3.292a1 1 0 00.95.69h3.462c.969 0 1.371 1.24.588 1.81l-2.8 2.034a1 1 0 00-.364 1.118l1.07 3.292c.3.921-.755 1.688-1.54 1.118l-2.8-2.034a1 1 0 00-1.175 0l-2.8 2.034c-.784.57-1.838-.197-1.539-1.118l1.07-3.292a1 1 0 00-.364-1.118L2.98 8.72c-.783-.57-.38-1.81.588-1.81h3.461a1 1 0 00.951-.69l1.07-3.292z"/></svg>'
  },
  {
    path: '/users',
    label: '用户管理',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path d="M9 6a3 3 0 11-6 0 3 3 0 016 0zM17 6a3 3 0 11-6 0 3 3 0 016 0zM12.93 17c.046-.327.07-.66.07-1a6.97 6.97 0 00-1.5-4.33A5 5 0 0119 16v1h-6.07zM6 11a5 5 0 015 5v1H1v-1a5 5 0 015-5z"/></svg>'
  },
  {
    path: '/drugs',
    label: '药品库管理',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M7 2a1 1 0 00-.707 1.707L7 4.414v3.758a1 1 0 01-.293.707l-4 4C.817 14.769 2.156 18 4.828 18h10.344c2.672 0 4.011-3.231 2.122-5.121l-4-4A1 1 0 0113 8.172V4.414l.707-.707A1 1 0 0013 2H7zm2 6.172V4h2v4.172a3 3 0 00.879 2.12l1.027 1.028a4 4 0 00-2.171.102l-.47.156a4 4 0 01-2.53 0l-.563-.187 1.116-1.116A3 3 0 009 8.172z" clip-rule="evenodd"/></svg>'
  },
  {
    path: '/agent-knowledge',
    label: '依尼知识库',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path d="M10 2a6 6 0 00-6 6v1.5A2.5 2.5 0 002.5 12v1A2.5 2.5 0 005 15.5h.5V17a1 1 0 001 1h7a1 1 0 001-1v-1.5H15a2.5 2.5 0 002.5-2.5v-1A2.5 2.5 0 0015 9.5V8a6 6 0 00-5-5.916V2z"/></svg>'
  },
  {
    path: '/agent-workflow-graph',
    label: '工作流设计图',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path d="M4 3a1 1 0 000 2h1v10a1 1 0 102 0V9h2.2a3.5 3.5 0 106.9-1H7V5h7.1a3.5 3.5 0 106.9-1H4zm12.5 1.5a1 1 0 100 2 1 1 0 000-2zm0 4a1 1 0 100 2 1 1 0 000-2z"/></svg>'
  },
  {
    path: '/agent-workflow',
    label: 'AI 工作流看板',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path d="M3 3a1 1 0 000 2h2.28a4.002 4.002 0 007.44 2H16a1 1 0 110 2h-3.28a4.002 4.002 0 01-7.44 2H3a1 1 0 100 2h2.28A4 4 0 1012.9 13H16a3 3 0 000-6h-3.1a4 4 0 00-7.62-2H3z"/></svg>'
  },
  {
    path: '/feedback',
    label: '用户反馈',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M18 10c0 3.866-3.582 7-8 7a8.841 8.841 0 01-4.083-.98L2 17l1.338-3.123C2.493 12.767 2 11.434 2 10c0-3.866 3.582-7 8-7s8 3.134 8 7zM7 9H5v2h2V9zm8 0h-2v2h2V9zM9 9h2v2H9V9z" clip-rule="evenodd"/></svg>'
  },
  {
    path: '/admins',
    label: '管理员管理',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M2.166 4.999A11.954 11.954 0 0010 1.944 11.954 11.954 0 0017.834 5c.11.65.166 1.32.166 2.001 0 5.225-3.34 9.67-8 11.317C5.34 16.67 2 12.225 2 7c0-.682.057-1.35.166-2.001zm11.541 3.708a1 1 0 00-1.414-1.414L9 10.586 7.707 9.293a1 1 0 00-1.414 1.414l2 2a1 1 0 001.414 0l4-4z" clip-rule="evenodd"/></svg>'
  }
]

const collapseIcon = computed(() =>
  appStore.sidebarCollapsed
    ? '<svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M7.293 14.707a1 1 0 010-1.414L10.586 10 7.293 6.707a1 1 0 011.414-1.414l4 4a1 1 0 010 1.414l-4 4a1 1 0 01-1.414 0z" clip-rule="evenodd"/></svg>'
    : '<svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M12.707 5.293a1 1 0 010 1.414L9.414 10l3.293 3.293a1 1 0 01-1.414 1.414l-4-4a1 1 0 010-1.414l4-4a1 1 0 011.414 0z" clip-rule="evenodd"/></svg>'
)
</script>

<style scoped>
.sidebar {
  width: 232px;
  height: 100vh;
  background: var(--bg-sidebar);
  display: flex;
  flex-direction: column;
  transition: width var(--duration-normal) var(--ease-out);
  position: relative;
  z-index: 100;
  overflow: hidden;
  border-right: 1px solid rgba(255, 255, 255, 0.04);
  flex-shrink: 0;
}
.sidebar.collapsed { width: 72px; }

.sidebar-logo {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 22px 18px 24px;
  min-height: 76px;
}
.logo-mark { flex-shrink: 0; }
.logo-mark svg { width: 32px; height: 32px; display: block; filter: drop-shadow(0 4px 10px rgba(47, 127, 209, 0.35)); }
.logo-copy {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.logo-text {
  font-family: 'Outfit', sans-serif;
  font-size: 1.05rem;
  font-weight: 700;
  color: #fff;
  white-space: nowrap;
  letter-spacing: 0.02em;
}
.logo-sub {
  font-size: 0.7rem;
  color: var(--text-sidebar);
  letter-spacing: 0.04em;
}

.sidebar-nav {
  flex: 1;
  padding: 0 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  overflow-y: auto;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  color: var(--text-sidebar);
  transition: background var(--duration-fast), color var(--duration-fast);
  cursor: pointer;
  position: relative;
  white-space: nowrap;
  border: none;
  background: transparent;
  width: 100%;
  text-align: left;
  font: inherit;
}
.nav-item:hover {
  background: var(--bg-sidebar-hover);
  color: var(--text-sidebar-active);
}
.nav-item.active {
  background: var(--bg-sidebar-active);
  color: var(--text-sidebar-active);
}
.nav-item.active::before {
  content: '';
  position: absolute;
  left: -10px;
  top: 50%;
  transform: translateY(-50%);
  width: 3px;
  height: 18px;
  background: var(--primary-light);
  border-radius: 0 3px 3px 0;
  box-shadow: 0 0 10px rgba(91, 163, 224, 0.55);
}

.nav-icon { flex-shrink: 0; width: 20px; height: 20px; }
.nav-icon :deep(svg) { width: 20px; height: 20px; }
.nav-label { font-size: 0.88rem; font-weight: 500; }

.sidebar-bottom {
  padding: 10px;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
}
.collapse-btn { margin: 0; }

.fade-enter-active { transition: opacity 0.15s; }
.fade-leave-active { transition: opacity 0.1s; }
.fade-enter-from, .fade-leave-to { opacity: 0; }
</style>
