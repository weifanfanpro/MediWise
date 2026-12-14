<template>
  <div class="slots-picker">
    <div v-if="ranges.length" class="slot-chips">
      <span v-for="(r, i) in ranges" :key="r.label + i" class="slot-chip">
        {{ r.label }}
        <button type="button" class="chip-remove" title="删除此时段" @click="removeAt(i)">×</button>
      </span>
    </div>
    <p v-else class="slot-empty">暂未添加时段，点击下方添加</p>

    <div class="slot-add-row">
      <label class="time-field">
        <span>开始</span>
        <input v-model="draftStart" type="time" class="form-input time-input" step="300" />
      </label>
      <span class="time-sep">至</span>
      <label class="time-field">
        <span>结束</span>
        <input v-model="draftEnd" type="time" class="form-input time-input" step="300" />
      </label>
      <button type="button" class="btn btn-secondary add-btn" :disabled="!canAdd" @click="addRange">
        添加时段
      </button>
    </div>
    <p v-if="error" class="slot-error">{{ error }}</p>
    <p class="slot-hint">格式与 App 一致：如 08:00-09:00，可添加多段</p>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  /** 存库字符串：`08:00-09:00,12:00-13:00` */
  modelValue: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue'])

const draftStart = ref('08:00')
const draftEnd = ref('09:00')
const error = ref('')

const RANGE_RE = /(\d{1,2}:\d{2})\s*[-~～到至]\s*(\d{1,2}:\d{2})/
const POINT_RE = /^\d{1,2}:\d{2}$/

function normalizeTime(raw) {
  const [h, m] = raw.split(':').map(Number)
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`
}

function toMinutes(hm) {
  const [h, m] = hm.split(':').map(Number)
  return h * 60 + m
}

function parse(raw) {
  if (!raw || !String(raw).trim()) return []
  return String(raw)
    .split(/[,，;；]/)
    .map(s => s.trim())
    .map(token => {
      const range = token.match(RANGE_RE)
      if (range) {
        return { start: normalizeTime(range[1]), end: normalizeTime(range[2]) }
      }
      if (POINT_RE.test(token)) {
        // 兼容旧单点：当作 1 小时窗
        const start = normalizeTime(token)
        const endMin = toMinutes(start) + 60
        const end = `${String(Math.floor(endMin / 60) % 24).padStart(2, '0')}:${String(endMin % 60).padStart(2, '0')}`
        return { start, end }
      }
      return null
    })
    .filter(r => r && toMinutes(r.start) < toMinutes(r.end))
    .map(r => ({ ...r, label: `${r.start}-${r.end}` }))
    .filter((r, i, arr) => arr.findIndex(x => x.label === r.label) === i)
    .sort((a, b) => toMinutes(a.start) - toMinutes(b.start))
}

function format(list) {
  if (!list.length) return ''
  return list.map(r => r.label).join(',')
}

const ranges = computed(() => parse(props.modelValue))

const canAdd = computed(() => {
  if (!draftStart.value || !draftEnd.value) return false
  return toMinutes(draftStart.value) < toMinutes(draftEnd.value)
})

function addRange() {
  error.value = ''
  if (!canAdd.value) {
    error.value = '结束时间须晚于开始时间'
    return
  }
  const start = normalizeTime(draftStart.value)
  const end = normalizeTime(draftEnd.value)
  const next = parse(props.modelValue)
  const label = `${start}-${end}`
  if (next.some(r => r.label === label)) {
    error.value = '该时段已添加'
    return
  }
  next.push({ start, end, label })
  next.sort((a, b) => toMinutes(a.start) - toMinutes(b.start))
  emit('update:modelValue', format(next))
}

function removeAt(index) {
  const next = [...ranges.value]
  next.splice(index, 1)
  emit('update:modelValue', format(next))
}

watch(() => props.modelValue, () => { error.value = '' })
</script>

<style scoped>
.slots-picker { display: flex; flex-direction: column; gap: 10px; }
.slot-chips { display: flex; flex-wrap: wrap; gap: 8px; }
.slot-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border-radius: 999px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  font-size: 0.82rem;
  font-weight: 500;
}
.chip-remove {
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  cursor: pointer;
  font-size: 1rem;
  line-height: 1;
  padding: 0 2px;
}
.chip-remove:hover { color: var(--danger); }
.slot-empty { margin: 0; font-size: 0.82rem; color: var(--text-tertiary); }

.slot-add-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 10px;
}
.time-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 0.78rem;
  color: var(--text-tertiary);
  font-weight: 500;
}
.time-input {
  width: 128px;
  min-width: 128px;
  padding: 8px 10px;
}
.time-sep {
  padding-bottom: 10px;
  color: var(--text-tertiary);
  font-size: 0.85rem;
}
.add-btn { height: 38px; }
.slot-error { margin: 0; font-size: 0.78rem; color: var(--danger); }
.slot-hint { margin: 0; font-size: 0.75rem; color: var(--text-tertiary); }

@media (max-width: 560px) {
  .time-input { width: 100%; min-width: 0; }
  .slot-add-row { align-items: stretch; }
  .time-sep { padding-bottom: 0; text-align: center; }
}
</style>
