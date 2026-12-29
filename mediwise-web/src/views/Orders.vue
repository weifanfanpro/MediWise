<template>
  <div class="page-shell">
    <!-- 顶部 4 列临床指标卡 -->
    <section class="page-metrics" aria-label="订单概览">
      <article v-for="s in summary" :key="s.key" class="metric-card">
        <div class="metric-card__top">
          <span class="metric-dot" :class="`metric-dot--${s.tone}`" aria-hidden="true"></span>
          <span class="metric-card__label">{{ s.label }}</span>
        </div>
        <div class="metric-card__bottom">
          <span class="metric-card__value">{{ s.value }}</span>
          <span class="metric-card__sub">{{ s.sub }}</span>
        </div>
      </article>
    </section>

    <DataTable
      title="积分商城订单"
      subtitle="查看并推进积分兑换订单履约进度（状态与 App 端实时一致）"
      :columns="columns"
      :data="paginatedOrders"
      :show-pagination="true"
      :current-page="currentPage"
      :page-size="pageSize"
      :total="filteredOrders.length"
      @page-change="currentPage = $event"
    >
      <template #filters>
        <div class="filters-bar">
          <div class="search-box">
            <svg class="search-box__icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <circle cx="9" cy="9" r="5.5" />
              <path d="M13.5 13.5L17 17" />
            </svg>
            <input
              v-model="searchQuery"
              type="text"
              placeholder="搜索订单号 / 用户 ID…"
              class="search-box__input"
            />
            <button
              v-if="searchQuery"
              type="button"
              class="search-box__clear"
              aria-label="清空搜索"
              @click="searchQuery = ''"
            >
              ×
            </button>
          </div>

          <SegmentedControl
            v-model="statusFilter"
            :options="statusFilterOptions"
            aria-label="按订单状态筛选"
          />
        </div>
      </template>

      <template #cell-orderId="{ value }">
        <code class="mono-code">{{ value || '-' }}</code>
      </template>

      <template #cell-userId="{ value }">
        <span class="user-id-text">{{ value || '-' }}</span>
      </template>

      <template #cell-pointsCost="{ value }">
        <span class="points-chip">{{ value ?? 0 }} 积分</span>
      </template>

      <template #cell-status="{ value }">
        <span class="pill-badge" :class="statusToneClass(value)">
          <span class="pill-dot" aria-hidden="true"></span>
          {{ statusLabel(value) }}
        </span>
      </template>

      <template #cell-createdAt="{ value }">
        <span class="time-text">{{ formatTime(value) }}</span>
      </template>

      <template #cell-actions="{ row }">
        <button
          v-if="canAdvance(row.status)"
          type="button"
          class="btn btn-primary btn-sm"
          @click="advanceOrder(row)"
        >
          {{ advanceLabel(row.status) }}
        </button>
        <span v-else class="done-text">已完成</span>
      </template>
    </DataTable>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted } from 'vue'
import DataTable from '../components/DataTable.vue'
import SegmentedControl from '../components/SegmentedControl.vue'
import { get, post } from '@/utils/request'
import { alertDialog, toast } from '@/utils/dialog'
import { ERROR_MESSAGES, toErrorMessage } from '@/utils/errorMessage'

const orders = ref([])
const searchQuery = ref('')
const statusFilter = ref('')
const currentPage = ref(1)
const pageSize = 10

/** 与后端 AppConstants 订单状态对齐 */
const statusList = [
  { value: 'created', label: '已创建' },
  { value: 'paid', label: '已支付' },
  { value: 'packing', label: '打包中' },
  { value: 'shipping', label: '配送中' },
  { value: 'delivered', label: '已送达' }
]

const statusFilterOptions = [
  { value: '', label: '全部' },
  ...statusList
]

const summary = computed(() => {
  const total = orders.value.length
  const created = orders.value.filter(o => o.status === 'created').length
  const shipping = orders.value.filter(o => o.status === 'shipping').length
  const delivered = orders.value.filter(o => o.status === 'delivered').length
  return [
    { key: 'total', label: '总订单数', value: total, sub: '累计兑换订单', tone: 'blue' },
    { key: 'created', label: '待支付 / 待处理', value: created, sub: '已创建状态', tone: 'amber' },
    { key: 'shipping', label: '配送中', value: shipping, sub: '物流履约中', tone: 'navy' },
    { key: 'delivered', label: '已送达', value: delivered, sub: '履约完成', tone: 'mint' }
  ]
})

const columns = [
  { key: 'orderId', label: '订单号', width: '190px' },
  { key: 'userId', label: '用户 ID', width: '160px' },
  { key: 'pointsCost', label: '消耗积分', width: '120px' },
  { key: 'status', label: '订单状态', width: '115px' },
  { key: 'createdAt', label: '创建时间', width: '175px' },
  { key: 'actions', label: '履约操作', width: '120px' }
]

const filteredOrders = computed(() =>
  orders.value.filter(o => {
    if (searchQuery.value) {
      const q = searchQuery.value.trim().toLowerCase()
      const hitOrder = (o.orderId || '').toLowerCase().includes(q)
      const hitUser = (o.userId || '').toLowerCase().includes(q)
      if (!hitOrder && !hitUser) return false
    }
    if (statusFilter.value && o.status !== statusFilter.value) return false
    return true
  })
)

const paginatedOrders = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredOrders.value.slice(start, start + pageSize)
})

watch([searchQuery, statusFilter], () => {
  currentPage.value = 1
})

function formatTime(v) {
  if (!v) return '-'
  const s = String(v).replace('T', ' ')
  return s.length > 19 ? s.slice(0, 19) : s
}

function statusLabel(s) {
  return statusList.find(x => x.value === s)?.label || s || '-'
}

function statusToneClass(s) {
  const map = {
    created: 'pill-badge--amber',
    paid: 'pill-badge--blue',
    packing: 'pill-badge--blue',
    shipping: 'pill-badge--blue',
    delivered: 'pill-badge--mint'
  }
  return map[s] || 'pill-badge--neutral'
}

function canAdvance(status) {
  return ['created', 'paid', 'packing', 'shipping'].includes(status)
}

function advanceLabel(status) {
  const map = {
    created: '确认支付',
    paid: '开始打包',
    packing: '开始配送',
    shipping: '确认送达'
  }
  return map[status] || ''
}

async function loadOrders() {
  try {
    orders.value = await get('/admin/orders')
  } catch (e) {
    console.error('加载订单失败:', e)
    toast(toErrorMessage(e, ERROR_MESSAGES.LOAD_FAILED), { tone: 'danger' })
  }
}

async function advanceOrder(row) {
  try {
    await post(`/admin/orders/${row.orderId}/advance`)
    toast('订单状态已更新', { tone: 'success' })
    await loadOrders()
  } catch (e) {
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.OPERATION_FAILED), { title: '操作失败', tone: 'danger' })
  }
}

onMounted(loadOrders)
</script>

<style scoped>
.page-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.metric-card {
  padding: 16px 20px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-lg);
  background: var(--bg-card);
  box-shadow: var(--shadow-sm);
  display: flex;
  flex-direction: column;
  gap: 10px;
  transition: border-color var(--duration-fast) var(--ease-out), transform var(--duration-fast) var(--ease-out);
}

.metric-card:hover {
  border-color: var(--border);
  transform: translateY(-1px);
}

.metric-card__top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.metric-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}
.metric-dot--blue { background: var(--primary); }
.metric-dot--mint { background: var(--accent); }
.metric-dot--amber { background: var(--accent-amber); }
.metric-dot--navy { background: var(--dot-navy); }

.metric-card__label {
  font-size: 0.82rem;
  font-weight: 500;
  color: var(--text-secondary);
}

.metric-card__bottom {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.metric-card__value {
  font-family: 'Outfit', sans-serif;
  font-size: 1.65rem;
  font-weight: 700;
  line-height: 1.1;
  color: var(--text-heading);
  font-variant-numeric: tabular-nums;
}

.metric-card__sub {
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

.filters-bar {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
  width: 300px;
  min-width: 240px;
}

.search-box__icon {
  position: absolute;
  left: 11px;
  width: 16px;
  height: 16px;
  color: var(--text-tertiary);
  pointer-events: none;
}

.search-box__input {
  width: 100%;
  height: 36px;
  padding: 0 30px 0 34px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  background: var(--bg-card);
  color: var(--text-heading);
  font-size: 0.85rem;
  outline: none;
  transition: border-color var(--duration-fast), box-shadow var(--duration-fast);
}

.search-box__input:focus {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-glow);
}

.search-box__clear {
  position: absolute;
  right: 6px;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: 50%;
  background: transparent;
  color: var(--text-tertiary);
  font-size: 1rem;
  line-height: 1;
  display: grid;
  place-items: center;
}

.search-box__clear:hover {
  background: var(--bg-muted);
  color: var(--text-heading);
}

.mono-code {
  display: inline-block;
  padding: 2px 8px;
  border: 1px solid var(--border-light);
  border-radius: 6px;
  background: var(--bg-root);
  color: var(--text-heading);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.78rem;
}

.user-id-text,
.time-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--text-secondary);
}

.points-chip {
  display: inline-block;
  padding: 3px 9px;
  border-radius: 6px;
  background: var(--accent-amber-soft);
  color: var(--text-amber);
  font-family: 'Outfit', sans-serif;
  font-size: 0.82rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.pill-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: var(--radius-full);
  font-size: 0.78rem;
  font-weight: 500;
  white-space: nowrap;
}

.pill-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
}

.pill-badge--mint {
  background: var(--accent-soft);
  color: var(--text-mint);
}

.pill-badge--blue {
  background: var(--primary-ghost);
  color: var(--primary-dark);
}

.pill-badge--amber {
  background: var(--accent-amber-soft);
  color: var(--text-amber);
}

.pill-badge--neutral {
  background: var(--bg-muted);
  color: var(--text-secondary);
}

.done-text {
  font-size: 0.8rem;
  color: var(--text-tertiary);
}

@media (max-width: 1100px) {
  .page-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .page-metrics {
    grid-template-columns: 1fr;
  }
  .search-box {
    width: 100%;
  }
}
</style>
