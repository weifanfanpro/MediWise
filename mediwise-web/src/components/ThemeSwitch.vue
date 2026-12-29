<template>
  <div class="theme-switch" role="radiogroup" aria-label="外观主题">
    <div
      class="theme-switch__thumb"
      :style="{ transform: `translateX(${activeIndex * 100}%)` }"
      aria-hidden="true"
    ></div>
    <button
      v-for="opt in options"
      :key="opt.value"
      type="button"
      class="theme-switch__btn"
      :class="{ active: preference === opt.value }"
      role="radio"
      :aria-checked="preference === opt.value"
      :aria-label="opt.label"
      :title="opt.label"
      @click="setTheme(opt.value, $event)"
    >
      <span class="theme-switch__icon" v-html="opt.icon"></span>
    </button>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useTheme } from '../composables/useTheme'

const { preference, setTheme } = useTheme()

const options = [
  {
    value: 'light',
    label: '浅色主题',
    icon: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="4"/><path d="M12 2.5v2M12 19.5v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2.5 12h2M19.5 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>'
  },
  {
    value: 'dark',
    label: '深色主题',
    icon: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M20.5 14.2A8.5 8.5 0 0 1 9.8 3.5a8.5 8.5 0 1 0 10.7 10.7z"/></svg>'
  },
  {
    value: 'system',
    label: '跟随系统',
    icon: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="13" rx="2"/><path d="M8 20.5h8M12 17v3.5"/></svg>'
  }
]

const activeIndex = computed(() => Math.max(0, options.findIndex(o => o.value === preference.value)))
</script>

<style scoped>
.theme-switch {
  position: relative;
  display: inline-flex;
  align-items: center;
  padding: 3px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  background: var(--bg-root);
  flex-shrink: 0;
}

.theme-switch__thumb {
  position: absolute;
  top: 3px;
  left: 3px;
  width: 30px;
  height: 28px;
  border: 1px solid var(--border);
  border-radius: 6px;
  background: var(--bg-card);
  box-shadow: var(--shadow-sm);
  pointer-events: none;
  transition: transform 220ms cubic-bezier(0.22, 1, 0.36, 1);
}

.theme-switch__btn {
  position: relative;
  z-index: 1;
  width: 30px;
  height: 28px;
  padding: 0;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--text-tertiary);
  display: grid;
  place-items: center;
  cursor: pointer;
  transition: color var(--duration-fast) var(--ease-out);
}

.theme-switch__btn:hover {
  color: var(--text-heading);
}

.theme-switch__btn.active {
  color: var(--primary-dark);
}

.theme-switch__btn:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: -1px;
}

.theme-switch__icon {
  width: 16px;
  height: 16px;
  display: block;
}

.theme-switch__icon :deep(svg) {
  width: 16px;
  height: 16px;
  display: block;
}

@media (prefers-reduced-motion: reduce) {
  .theme-switch__thumb {
    transition: none;
  }
}
</style>
