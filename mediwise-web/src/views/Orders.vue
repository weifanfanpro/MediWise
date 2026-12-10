<template>
  <div class="page-container">
    <div class="summary-row stagger-in">
      <div class="mini-stat" v-for="s in summary" :key="s.label">
        <span class="mini-stat-value" :style="{ color: s.color }">{{ s.value }}</span>
        <span class="mini-stat-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="订单管理"
      subtitle="管理积分商城订单（状态与 App 一致）"
      :columns="columns"
      :data="filteredOrders"
      :show-pagination="false"
    >
      <template #filters>
        <input v-model="searchQuery" type="text" placeholder="搜索订单号 / 用户ID..." class="filter-input" />
        <select v-model="statusFilter" class="filter-select">
          <option value="">全部状态</option>
          <option v-for="s in statusList" :key="s.value" :value="s.value">{{ s.label }}</option>
        </select>
      </template>

      <template #cell-status="{ value }">
        <span class="status-badge" :class="statusClass(value)">{{ statusLabel(value) }}</span>
      </template>

      <template #cell-actions="{ row }">
        <button
          v-if="canAdvance(row.status)"
          class="btn btn-primary btn-sm"
          @click="advanceOrder(row)"
        >
          {{ advanceLabel(row.status) }}
        </button>
      </template>
    </DataTable>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import DataTable from '../components/DataTable.vue'
import { get, post } from '@/utils/request'

const orders = ref([])
const searchQuery = ref('')
const statusFilter = ref('')

/** 与后端 AppConstants 订单状态对齐 */
const statusList = [
  { value: 'created', label: '已创建' },
  { value: 'paid', label: '已支付' },
  { value: 'packing', label: '打包中' },
  { value: 'shipping', label: '配送中' },
  { value: 'delivered', label: '已送达' }
]

const summary = computed(() => [
  { label: '总订单', value: orders.value.length, color: '#0A6E5D' },
  { label: '已创建', value: orders.value.filter(o => o.status === 'created').length, color: '#F59E0B' },
  { label: '配送中', value: orders.value.filter(o => o.status === 'shipping').length, color: '#3B82F6' },
  { label: '已送达', value: orders.value.filter(o => o.status === 'delivered').length, color: '#10B981' }
])

const columns = [
  { key: 'orderId', label: '订单号', width: '180px' },
  { key: 'userId', label: '用户 ID', width: '160px' },
  { key: 'pointsCost', label: '消耗积分', width: '100px' },
  { key: 'status', label: '状态', width: '100px' },
  { key: 'createdAt', label: '创建时间', width: '180px' },
  { key: 'actions', label: '操作', width: '120px' }
]

const filteredOrders = computed(() =>
  orders.value.filter(o => {
    if (searchQuery.value) {
      const q = searchQuery.value.toLowerCase()
      const hitOrder = (o.orderId || '').toLowerCase().includes(q)
      const hitUser = (o.userId || '').toLowerCase().includes(q)
      if (!hitOrder && !hitUser) return false
    }
    if (statusFilter.value && o.status !== statusFilter.value) return false
    return true
  })
)

function statusLabel(s) {
  return statusList.find(x => x.value === s)?.label || s || '-'
}

function statusClass(s) {
  const map = {
    created: 'warning',
    paid: 'info',
    packing: 'info',
    shipping: 'info',
    delivered: 'success'
  }
  return map[s] || ''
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
  }
}

async function advanceOrder(row) {
  try {
    await post(`/admin/orders/${row.orderId}/advance`)
    await loadOrders()
  } catch (e) {
    alert('操作失败: ' + (e.message || '未知错误'))
  }
}

onMounted(loadOrders)
</script>

<style scoped>
.page-container { display: flex; flex-direction: column; gap: 20px; }
.summary-row { display: flex; gap: 14px; }
.mini-stat { flex: 1; background: var(--bg-card); border: 1px solid var(--border-light); border-radius: var(--radius-md); padding: 16px 20px; display: flex; flex-direction: column; gap: 2px; }
.mini-stat-value { font-family: 'Outfit', sans-serif; font-size: 1.5rem; font-weight: 700; }
.mini-stat-label { font-size: 0.82rem; color: var(--text-tertiary); }

.btn { display: inline-flex; align-items: center; gap: 6px; padding: 8px 16px; border-radius: var(--radius-sm); font-size: 0.85rem; font-weight: 500; border: none; cursor: pointer; }
.btn-sm { padding: 6px 12px; font-size: 0.78rem; }
.btn-primary { background: var(--primary); color: #fff; }
.btn-primary:hover { background: var(--primary-dark); }

.filter-input { padding: 8px 14px; border: 1px solid var(--border); border-radius: var(--radius-sm); font-size: 0.85rem; outline: none; background: var(--bg-card); min-width: 200px; }
.filter-input:focus { border-color: var(--primary); box-shadow: 0 0 0 3px var(--primary-ghost); }
.filter-select { padding: 8px 30px 8px 14px; border: 1px solid var(--border); border-radius: var(--radius-sm); font-size: 0.85rem; outline: none; background: var(--bg-card); appearance: none; cursor: pointer; }

.status-badge { display: inline-block; padding: 3px 10px; border-radius: var(--radius-full); font-size: 0.78rem; font-weight: 500; }
.status-badge.warning { background: rgba(245,158,11,0.12); color: #D97706; }
.status-badge.info { background: rgba(59,130,246,0.12); color: #2563EB; }
.status-badge.success { background: rgba(16,185,129,0.1); color: #059669; }
</style>
