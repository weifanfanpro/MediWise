<template>
  <aside class="sidebar" :class="{ collapsed: appStore.sidebarCollapsed }" aria-label="主导航">
    <div class="sidebar-brand">
      <BrandLogo size="sm" :icon-only="appStore.sidebarCollapsed" />
    </div>

    <nav ref="navRef" class="sidebar-nav">
      <!-- 激活态平滑滑块：随路由切换计算目标菜单项位置并平滑移动 -->
      <div
        v-show="pill.visible"
        class="nav-active-pill"
        :class="{ ready: pill.ready }"
        :style="{
          transform: `translateY(${pill.top}px)`,
          height: `${pill.height}px`
        }"
        aria-hidden="true"
      ></div>

      <div v-for="(group, groupIdx) in navGroups" :key="group.title" class="nav-group">
        <p v-if="!appStore.sidebarCollapsed" class="nav-group__title">{{ group.title }}</p>
        <div v-else-if="groupIdx > 0" class="nav-group__divider" aria-hidden="true"></div>

        <router-link
          v-for="item in group.items"
          :key="item.path"
          :to="item.path"
          class="nav-item"
          :class="{ active: $route.path === item.path }"
          :title="appStore.sidebarCollapsed ? item.label : undefined"
        >
          <span class="nav-icon" aria-hidden="true" v-html="item.icon"></span>
          <span v-if="!appStore.sidebarCollapsed" class="nav-label">{{ item.label }}</span>
        </router-link>
      </div>
    </nav>

    <div class="sidebar-footer">
      <button
        type="button"
        class="collapse-btn"
        :aria-label="appStore.sidebarCollapsed ? '展开侧边栏' : '收起侧边栏'"
        :title="appStore.sidebarCollapsed ? '展开菜单' : '收起菜单'"
        @click="appStore.toggleSidebar"
      >
        <span class="nav-icon" aria-hidden="true" v-html="collapseIcon"></span>
        <span v-if="!appStore.sidebarCollapsed" class="nav-label">收起菜单</span>
      </button>
    </div>
  </aside>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useAppStore } from '../stores/app'
import BrandLogo from './BrandLogo.vue'

const route = useRoute()
const appStore = useAppStore()
const navRef = ref(null)

const pill = reactive({
  top: 0,
  height: 38,
  visible: false,
  ready: false
})

async function syncPill(enableTransition = true) {
  await nextTick()
  const nav = navRef.value
  if (!nav) return
  const activeEl = nav.querySelector('.nav-item.active')
  if (!activeEl) {
    pill.visible = false
    return
  }
  const navRect = nav.getBoundingClientRect()
  const itemRect = activeEl.getBoundingClientRect()
  pill.top = itemRect.top - navRect.top + nav.scrollTop
  pill.height = itemRect.height
  pill.visible = true
  if (enableTransition && !pill.ready) {
    requestAnimationFrame(() => {
      pill.ready = true
    })
  }
}

onMounted(() => {
  syncPill(true)
})

watch(
  () => route.path,
  () => syncPill(true)
)

watch(
  () => appStore.sidebarCollapsed,
  () => syncPill(true)
)

// 按真实业务域分组，降低长列表扫描负担
const navGroups = [
  {
    title: '概览',
    items: [
      {
        path: '/dashboard',
        label: '数据看板',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="6" height="6" rx="1.5"/><rect x="11" y="3" width="6" height="6" rx="1.5"/><rect x="3" y="11" width="6" height="6" rx="1.5"/><rect x="11" y="11" width="6" height="6" rx="1.5"/></svg>'
      }
    ]
  },
  {
    title: '药事与交易',
    items: [
      {
        path: '/drugs',
        label: '药品库管理',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M8.5 3.5l8 8a3.536 3.536 0 01-5 5l-8-8a3.536 3.536 0 015-5z"/><path d="M7.5 12.5l5-5"/></svg>'
      },
      {
        path: '/products',
        label: '商品管理',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M6 6V5a4 4 0 018 0v1"/><path d="M4.5 6h11l1 10.5A1.5 1.5 0 0115 18H5a1.5 1.5 0 01-1.5-1.5L4.5 6z"/></svg>'
      },
      {
        path: '/orders',
        label: '订单管理',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M5 3.5h7.5L16 7v9.5a1.5 1.5 0 01-1.5 1.5h-9A1.5 1.5 0 014 16.5V5A1.5 1.5 0 015 3.5z"/><path d="M7.5 10h5M7.5 13.5h3.5"/></svg>'
      },
      {
        path: '/points',
        label: '积分管理',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><circle cx="10" cy="10" r="7"/><path d="M10 6.5l1.05 2.2 2.45.3-1.8 1.7.45 2.4L10 11.95 7.85 13.1l.45-2.4-1.8-1.7 2.45-.3L10 6.5z"/></svg>'
      }
    ]
  },
  {
    title: '依尼智能',
    items: [
      {
        path: '/agent-knowledge',
        label: '依尼知识库',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M4 4.5A2.5 2.5 0 016.5 2H16v14H6.5A2.5 2.5 0 004 18V4.5z"/><path d="M4 15.5A2.5 2.5 0 016.5 13H16"/></svg>'
      },
      {
        path: '/agent-workflow-graph',
        label: '工作流预览',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><circle cx="5" cy="5" r="2"/><circle cx="15" cy="5" r="2"/><circle cx="15" cy="15" r="2"/><path d="M7 5h6M5 7v5a3 3 0 003 3h5"/></svg>'
      }
    ]
  },
  {
    title: '服务与权限',
    items: [
      {
        path: '/users',
        label: '用户管理',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><circle cx="8" cy="7" r="3"/><path d="M2.5 16.5a5.5 5.5 0 0111 0"/><circle cx="14.5" cy="7.5" r="2"/><path d="M15 12.5a3.5 3.5 0 012.5 3.3"/></svg>'
      },
      {
        path: '/feedback',
        label: '用户反馈',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M4 5.5A2.5 2.5 0 016.5 3h7A2.5 2.5 0 0116 5.5v5a2.5 2.5 0 01-2.5 2.5H9l-3.5 3v-3H6.5A2.5 2.5 0 014 10.5v-5z"/></svg>'
      },
      {
        path: '/admins',
        label: '管理员管理',
        icon: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M10 2.5l6 2.5v4.8c0 3.7-2.55 6.85-6 7.7-3.45-.85-6-4-6-7.7V5l6-2.5z"/><path d="M7.5 10l1.7 1.7 3.3-3.4"/></svg>'
      }
    ]
  }
]

const collapseIcon = computed(() =>
  appStore.sidebarCollapsed
    ? '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M8 5l5 5-5 5"/></svg>'
    : '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5l-5 5 5 5"/></svg>'
)
</script>

<style scoped>
.sidebar {
  width: 240px;
  height: 100vh;
  background: var(--bg-card);
  border-right: 1px solid var(--border-light);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  position: relative;
  z-index: 100;
  transition: width var(--duration-normal) var(--ease-out);
  overflow: hidden;
}

.sidebar.collapsed {
  width: 72px;
}

.sidebar-brand {
  height: 64px;
  padding: 0 18px;
  display: flex;
  align-items: center;
  border-bottom: 1px solid var(--border-light);
  flex-shrink: 0;
}

.sidebar.collapsed .sidebar-brand {
  padding: 0;
  justify-content: center;
}

.sidebar-nav {
  position: relative;
  flex: 1;
  padding: 14px 12px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  overflow-y: auto;
  overflow-x: hidden;
}

.sidebar.collapsed .sidebar-nav {
  padding: 14px 10px;
  gap: 8px;
}

.nav-active-pill {
  position: absolute;
  top: 0;
  left: 12px;
  right: 12px;
  border-radius: var(--radius-sm);
  background: var(--primary-ghost);
  pointer-events: none;
  z-index: 0;
  will-change: transform;
}

.nav-active-pill.ready {
  transition:
    transform 260ms cubic-bezier(0.22, 1, 0.36, 1),
    height 200ms var(--ease-out);
}

.nav-active-pill::before {
  content: '';
  position: absolute;
  left: -12px;
  top: 8px;
  bottom: 8px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--primary);
}

.sidebar.collapsed .nav-active-pill {
  left: 10px;
  right: 10px;
}

.sidebar.collapsed .nav-active-pill::before {
  left: -10px;
}

.nav-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.nav-group__title {
  margin: 0 0 4px;
  padding: 0 10px;
  font-size: 0.72rem;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--text-tertiary);
  white-space: nowrap;
}

.nav-group__divider {
  height: 1px;
  margin: 2px 8px 6px;
  background: var(--border-light);
}

.nav-item {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 11px;
  height: 38px;
  padding: 0 10px;
  border-radius: var(--radius-sm);
  color: var(--text-secondary);
  font-size: 0.88rem;
  font-weight: 500;
  white-space: nowrap;
  transition:
    background var(--duration-fast) var(--ease-out),
    color var(--duration-fast) var(--ease-out);
}

.sidebar.collapsed .nav-item {
  justify-content: center;
  padding: 0;
}

.nav-item:hover {
  background: var(--bg-muted);
  color: var(--text-heading);
}

.nav-item.active {
  background: transparent;
  color: var(--primary-dark);
  font-weight: 600;
}

.nav-item.active:hover {
  background: transparent;
  color: var(--primary-dark);
}

@media (prefers-reduced-motion: reduce) {
  .nav-active-pill.ready {
    transition: none;
  }
}

.nav-icon {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
}

.nav-icon :deep(svg) {
  width: 18px;
  height: 18px;
  display: block;
}

.nav-label {
  overflow: hidden;
  text-overflow: ellipsis;
}

.sidebar-footer {
  padding: 12px;
  border-top: 1px solid var(--border-light);
  flex-shrink: 0;
}

.sidebar.collapsed .sidebar-footer {
  padding: 12px 10px;
}

.collapse-btn {
  width: 100%;
  height: 36px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-tertiary);
  display: flex;
  align-items: center;
  gap: 11px;
  font-size: 0.84rem;
  font-weight: 500;
  white-space: nowrap;
  transition:
    background var(--duration-fast) var(--ease-out),
    color var(--duration-fast) var(--ease-out),
    border-color var(--duration-fast) var(--ease-out);
}

.sidebar.collapsed .collapse-btn {
  justify-content: center;
  padding: 0;
}

.collapse-btn:hover {
  background: var(--bg-muted);
  color: var(--text-heading);
}

.collapse-btn:focus-visible,
.nav-item:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: -2px;
}
</style>
