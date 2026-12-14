<template>
  <div class="page-shell dashboard">
    <section class="kpi-stage" style="perspective: 1200px">
      <div class="kpi-deck">
        <article
          v-for="(stat, i) in stats"
          :key="stat.label"
          class="kpi-tile"
          :style="{ '--i': i }"
        >
          <span class="kpi-label">{{ stat.label }}</span>
          <span class="kpi-value">{{ animatedValues[i] ?? stat.value }}</span>
        </article>
      </div>
    </section>

    <section class="panel quick-panel">
      <header class="quick-head">
        <h2>快捷入口</h2>
        <p>常用管理操作</p>
      </header>
      <div class="quick-grid">
        <button
          v-for="action in quickActions"
          :key="action.label"
          type="button"
          class="quick-item"
          @click="$router.push(action.path)"
        >
          <span class="quick-icon" v-html="action.icon"></span>
          <span class="quick-label">{{ action.label }}</span>
          <span class="quick-arrow" aria-hidden="true">→</span>
        </button>
      </div>
    </section>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { get } from '@/utils/request'

const rawData = ref({ totalUsers: 0, totalOrders: 0, totalProducts: 0, totalFeedbacks: 0 })
const animatedValues = reactive([0, 0, 0, 0])

const stats = [
  { label: '总用户数', key: 'totalUsers' },
  { label: '总订单数', key: 'totalOrders' },
  { label: '总商品数', key: 'totalProducts' },
  { label: '总反馈数', key: 'totalFeedbacks' }
]

const quickActions = [
  {
    label: '药品库管理',
    path: '/drugs',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor" width="18" height="18"><path fill-rule="evenodd" d="M7 2a1 1 0 00-.707 1.707L7 4.414v3.758a1 1 0 01-.293.707l-4 4C.817 14.769 2.156 18 4.828 18h10.344c2.672 0 4.011-3.231 2.122-5.121l-4-4A1 1 0 0113 8.172V4.414l.707-.707A1 1 0 0013 2H7z" clip-rule="evenodd"/></svg>'
  },
  {
    label: '依尼知识库',
    path: '/agent-knowledge',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor" width="18" height="18"><path d="M10 2a6 6 0 00-6 6v1.5A2.5 2.5 0 002.5 12v1A2.5 2.5 0 005 15.5h.5V17a1 1 0 001 1h7a1 1 0 001-1v-1.5H15a2.5 2.5 0 002.5-2.5v-1A2.5 2.5 0 0015 9.5V8a6 6 0 00-5-5.916V2z"/></svg>'
  },
  {
    label: '用户管理',
    path: '/users',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor" width="18" height="18"><path d="M9 6a3 3 0 11-6 0 3 3 0 016 0zM17 6a3 3 0 11-6 0 3 3 0 016 0zM12.93 17c.046-.327.07-.66.07-1a6.97 6.97 0 00-1.5-4.33A5 5 0 0119 16v1h-6.07zM6 11a5 5 0 015 5v1H1v-1a5 5 0 015-5z"/></svg>'
  },
  {
    label: '用户反馈',
    path: '/feedback',
    icon: '<svg viewBox="0 0 20 20" fill="currentColor" width="18" height="18"><path fill-rule="evenodd" d="M18 10c0 3.866-3.582 7-8 7a8.841 8.841 0 01-4.083-.98L2 17l1.338-3.123C2.493 12.767 2 11.434 2 10c0-3.866 3.582-7 8-7s8 3.134 8 7z" clip-rule="evenodd"/></svg>'
  }
]

onMounted(async () => {
  try {
    const data = await get('/admin/dashboard/summary')
    rawData.value = data
    stats.forEach((stat, i) => {
      const target = data[stat.key] || 0
      const duration = 900
      const start = performance.now()
      function animate(now) {
        const elapsed = now - start
        const progress = Math.min(elapsed / duration, 1)
        const eased = 1 - Math.pow(1 - progress, 3)
        animatedValues[i] = Math.floor(target * eased)
        if (progress < 1) requestAnimationFrame(animate)
      }
      requestAnimationFrame(animate)
    })
  } catch (e) {
    console.error('加载看板数据失败:', e)
  }
})
</script>

<style scoped>
.dashboard {
  gap: 22px;
}

.kpi-stage {
  transform-style: preserve-3d;
}

.kpi-deck {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14px;
  transform: rotateX(2deg);
  transform-style: preserve-3d;
}

.kpi-tile {
  position: relative;
  background: linear-gradient(165deg, #FFFFFF 0%, #F3F8FD 100%);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-lg);
  padding: 22px 20px 20px;
  box-shadow: var(--shadow-md), 0 1px 0 rgba(255,255,255,0.9) inset;
  transform: translateZ(calc(8px + var(--i) * 2px));
  transition: transform var(--duration-normal) var(--ease-out), box-shadow var(--duration-normal) var(--ease-out);
  overflow: hidden;
}
.kpi-tile::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 3px;
  background: linear-gradient(180deg, var(--primary-light), var(--primary-dark));
}
.kpi-tile:nth-child(2)::before {
  background: linear-gradient(180deg, #4BC4B6, var(--accent));
}
.kpi-tile:nth-child(3)::before {
  background: linear-gradient(180deg, #E8B35A, var(--accent-amber));
}
.kpi-tile:nth-child(4)::before {
  background: linear-gradient(180deg, #7BB8E8, var(--primary));
}
.kpi-tile:hover {
  transform: translateY(-3px) translateZ(18px);
  box-shadow: var(--shadow-float);
}
.kpi-label {
  display: block;
  font-size: 0.8rem;
  color: var(--text-tertiary);
  font-weight: 500;
  margin-bottom: 8px;
  padding-left: 6px;
}
.kpi-value {
  display: block;
  font-family: 'Outfit', sans-serif;
  font-size: 2rem;
  font-weight: 700;
  color: var(--text-primary);
  letter-spacing: -0.03em;
  line-height: 1;
  padding-left: 6px;
}

.quick-panel {
  padding: 20px 22px 22px;
}
.quick-head {
  margin-bottom: 14px;
}
.quick-head h2 {
  margin: 0;
  font-size: 1rem;
  font-weight: 600;
}
.quick-head p {
  margin: 4px 0 0;
  font-size: 0.8rem;
  color: var(--text-tertiary);
}

.quick-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
}

.quick-item {
  display: grid;
  grid-template-columns: 36px 1fr auto;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: var(--bg-card);
  cursor: pointer;
  text-align: left;
  font: inherit;
  color: var(--text-primary);
  transition:
    border-color var(--duration-fast),
    box-shadow var(--duration-fast),
    transform var(--duration-fast);
}
.quick-item:hover {
  border-color: var(--primary-light);
  box-shadow: var(--shadow-sm);
  transform: translateY(-2px);
}
.quick-item:active {
  transform: translateY(0);
}

.quick-icon {
  width: 36px;
  height: 36px;
  border-radius: 9px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  display: flex;
  align-items: center;
  justify-content: center;
}
.quick-icon :deep(svg) { width: 18px; height: 18px; }
.quick-label { font-size: 0.9rem; font-weight: 500; }
.quick-arrow {
  color: var(--text-tertiary);
  font-size: 0.95rem;
  transition: color var(--duration-fast), transform var(--duration-fast);
}
.quick-item:hover .quick-arrow {
  color: var(--primary);
  transform: translateX(3px);
}

@media (max-width: 1100px) {
  .kpi-deck { grid-template-columns: repeat(2, 1fr); transform: none; }
  .kpi-tile { transform: none; }
  .kpi-tile:hover { transform: translateY(-2px); }
}
@media (max-width: 640px) {
  .kpi-deck, .quick-grid { grid-template-columns: 1fr; }
}
</style>
