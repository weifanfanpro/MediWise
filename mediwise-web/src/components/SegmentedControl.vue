<template>
  <div ref="wrapRef" class="segmented" role="group" :aria-label="ariaLabel">
    <div
      v-show="thumb.visible"
      class="segmented__thumb"
      :class="{ ready: thumb.ready }"
      :style="{
        transform: `translateX(${thumb.left}px)`,
        width: `${thumb.width}px`
      }"
      aria-hidden="true"
    ></div>
    <button
      v-for="opt in options"
      :key="opt.value"
      type="button"
      class="segmented__btn"
      :class="{ active: modelValue === opt.value }"
      @click="$emit('update:modelValue', opt.value)"
    >
      {{ opt.label }}
    </button>
  </div>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref, watch } from 'vue'

const props = defineProps({
  modelValue: { type: [String, Number], default: '' },
  options: { type: Array, required: true },
  ariaLabel: { type: String, default: '状态筛选' }
})

defineEmits(['update:modelValue'])

const wrapRef = ref(null)
const thumb = reactive({ left: 0, width: 0, visible: false, ready: false })

async function syncThumb() {
  await nextTick()
  const wrap = wrapRef.value
  if (!wrap) return
  const activeBtn = wrap.querySelector('.segmented__btn.active')
  if (!activeBtn) {
    thumb.visible = false
    return
  }
  thumb.left = activeBtn.offsetLeft
  thumb.width = activeBtn.offsetWidth
  thumb.visible = true
  if (!thumb.ready) {
    requestAnimationFrame(() => {
      thumb.ready = true
    })
  }
}

onMounted(syncThumb)
watch(() => props.modelValue, syncThumb)
watch(() => props.options, syncThumb, { deep: true })
</script>

<style scoped>
.segmented {
  position: relative;
  display: inline-flex;
  padding: 3px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  background: var(--bg-root);
}

.segmented__thumb {
  position: absolute;
  top: 3px;
  bottom: 3px;
  left: 0;
  border-radius: 6px;
  background: var(--bg-card);
  box-shadow: var(--shadow-sm);
  pointer-events: none;
  z-index: 0;
  will-change: transform, width;
}

.segmented__thumb.ready {
  transition:
    transform 240ms cubic-bezier(0.22, 1, 0.36, 1),
    width 240ms cubic-bezier(0.22, 1, 0.36, 1);
}

.segmented__btn {
  position: relative;
  z-index: 1;
  height: 30px;
  padding: 0 12px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--text-secondary);
  font-size: 0.8rem;
  font-weight: 500;
  white-space: nowrap;
  transition: color var(--duration-fast);
}

.segmented__btn:hover {
  color: var(--text-heading);
}

.segmented__btn.active {
  color: var(--primary-dark);
  font-weight: 600;
}

@media (prefers-reduced-motion: reduce) {
  .segmented__thumb.ready {
    transition: none;
  }
}
</style>
