<template>
  <div class="data-table-wrapper panel">
    <div class="table-toolbar" v-if="title || subtitle || $slots.actions || $slots.filters">
      <div class="toolbar-main" v-if="title || subtitle || $slots.actions">
        <div class="table-title-area" v-if="title || subtitle">
          <h3 class="table-title" v-if="title">{{ title }}</h3>
          <span class="table-subtitle" v-if="subtitle">{{ subtitle }}</span>
        </div>
        <div class="table-actions">
          <slot name="actions" />
        </div>
      </div>
      <div class="table-filters" v-if="$slots.filters">
        <slot name="filters" />
      </div>
    </div>

    <div class="table-scroll">
      <table class="data-table">
        <thead>
          <tr>
            <th v-for="col in columns" :key="col.key" :style="col.width ? { width: col.width } : {}">
              {{ col.label }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(row, i) in data" :key="row.id || i" class="table-row">
            <td v-for="col in columns" :key="col.key">
              <slot :name="`cell-${col.key}`" :row="row" :value="row[col.key]">
                <span :class="getCellClass(col, row[col.key])">{{ row[col.key] }}</span>
              </slot>
            </td>
          </tr>
          <tr v-if="!data.length">
            <td :colspan="columns.length" class="empty-cell">
              <div class="empty-state">
                <svg viewBox="0 0 48 48" fill="none" class="empty-icon" aria-hidden="true">
                  <circle cx="24" cy="24" r="20" stroke="currentColor" stroke-width="1.5" stroke-dasharray="3 4"/>
                  <path d="M18 24h12" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/>
                </svg>
                <p>暂无数据</p>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <div class="table-footer" v-if="showPagination">
      <span class="pagination-info">共 {{ total || data.length }} 条记录</span>
      <div class="pagination">
        <button type="button" class="page-btn" :disabled="currentPage <= 1" @click="$emit('page-change', currentPage - 1)">
          <svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M12.707 5.293a1 1 0 010 1.414L9.414 10l3.293 3.293a1 1 0 01-1.414 1.414l-4-4a1 1 0 010-1.414l4-4a1 1 0 011.414 0z" clip-rule="evenodd"/></svg>
        </button>
        <button
          v-for="p in displayedPages"
          :key="p"
          type="button"
          class="page-btn"
          :class="{ active: p === currentPage }"
          @click="$emit('page-change', p)"
        >{{ p }}</button>
        <button type="button" class="page-btn" :disabled="currentPage >= totalPages" @click="$emit('page-change', currentPage + 1)">
          <svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M7.293 14.707a1 1 0 010-1.414L10.586 10 7.293 6.707a1 1 0 011.414-1.414l4 4a1 1 0 010 1.414l-4 4a1 1 0 01-1.414 0z" clip-rule="evenodd"/></svg>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  title: String,
  subtitle: String,
  columns: { type: Array, required: true },
  data: { type: Array, required: true },
  showPagination: { type: Boolean, default: true },
  currentPage: { type: Number, default: 1 },
  pageSize: { type: Number, default: 10 },
  total: Number
})

defineEmits(['page-change'])

const totalPages = computed(() => Math.ceil((props.total || props.data.length) / props.pageSize) || 1)
const displayedPages = computed(() => {
  const pages = []
  const start = Math.max(1, props.currentPage - 2)
  const end = Math.min(totalPages.value, start + 4)
  for (let i = start; i <= end; i++) pages.push(i)
  return pages
})

function getCellClass(col, value) {
  if (col.statusMap) return `status-tag ${col.statusMap[value] || ''}`
  return ''
}
</script>

<style scoped>
.data-table-wrapper {
  overflow: visible;
}

.table-toolbar {
  border-bottom: 1px solid var(--border-light);
}
.toolbar-main {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 16px 20px 12px;
}
.table-title {
  font-size: 0.95rem;
  font-weight: 600;
  margin: 0;
}
.table-subtitle {
  display: block;
  font-size: 0.78rem;
  color: var(--text-tertiary);
  margin-top: 2px;
  font-weight: 400;
}
.table-actions { display: flex; gap: 8px; flex-shrink: 0; }

.table-filters {
  padding: 0 20px 14px;
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  align-items: center;
}

.table-scroll {
  overflow-x: auto;
  /* 保持空列表与少量数据时的容器高度稳定，避免筛选切换时页面上下跳动 */
  min-height: 440px;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.88rem;
}
.data-table thead { background: var(--bg-muted); }
.data-table th {
  padding: 10px 18px;
  text-align: left;
  font-weight: 600;
  font-size: 0.74rem;
  color: var(--text-tertiary);
  letter-spacing: 0.03em;
  white-space: nowrap;
}
.data-table td {
  padding: 12px 18px;
  border-bottom: 1px solid var(--border-light);
  color: var(--text-secondary);
  vertical-align: middle;
}
.table-row { transition: background var(--duration-fast); }
.table-row:hover { background: var(--primary-ghost); }
.table-row:last-child td { border-bottom: none; }

.status-tag {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 6px;
  font-size: 0.78rem;
  font-weight: 500;
}
.status-tag.success { background: var(--accent-soft); color: var(--text-mint); }
.status-tag.warning { background: var(--accent-amber-soft); color: var(--text-amber); }
.status-tag.danger { background: rgba(224, 69, 69, 0.14); color: var(--text-red); }
.status-tag.info { background: var(--primary-ghost); color: var(--primary-dark); }
.status-tag.default { background: var(--bg-muted); color: var(--text-secondary); }

.empty-cell {
  height: 396px;
  padding: 0 20px !important;
  border-bottom: none !important;
}
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: var(--text-tertiary);
}
.empty-icon { width: 40px; height: 40px; opacity: 0.7; }
.empty-state p { font-size: 0.88rem; }

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 20px;
  border-top: 1px solid var(--border-light);
}
.pagination-info { font-size: 0.8rem; color: var(--text-tertiary); }
.pagination { display: flex; gap: 4px; }
.page-btn {
  width: 30px;
  height: 30px;
  border: 1px solid var(--border);
  background: var(--bg-card);
  border-radius: var(--radius-sm);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 0.8rem;
  color: var(--text-secondary);
  transition: all var(--duration-fast);
}
.page-btn:hover:not(:disabled) {
  border-color: var(--primary);
  color: var(--primary);
}
.page-btn.active {
  background: var(--primary-btn-bg);
  border-color: var(--primary-btn-bg);
  color: #fff;
}
.page-btn:disabled { opacity: 0.4; cursor: not-allowed; }
.page-btn svg { width: 16px; height: 16px; }
</style>
