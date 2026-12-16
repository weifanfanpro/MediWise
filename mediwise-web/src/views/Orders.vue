<template>
  <div class="page-shell">
    <div class="metric-strip">
      <div class="metric-item" v-for="s in summary" :key="s.label">
        <span class="metric-value">{{ s.value }}</span>
        <span class="metric-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="订单列表"
      subtitle="积分商城订单（状态与 App 一致）"
      :columns="columns"
      :data="filteredOrders"
      :show-pagination="false"
    >
      <template #filters>
        <input v-model="searchQuery" type="text" placeholder="搜索订单号 / 用户ID…" class="filter-input" />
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
import { alertDialog, toast } from '@/utils/dialog'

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
  { label: '总订单', value: orders.value.length },
  { label: '已创建', value: orders.value.filter(o => o.status === 'created').length },
  { label: '配送中', value: orders.value.filter(o => o.status === 'shipping').length },
  { label: '已送达', value: orders.value.filter(o => o.status === 'delivered').length }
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
    toast('订单状态已更新', { tone: 'success' })
    await loadOrders()
  } catch (e) {
    await alertDialog('操作失败: ' + (e.message || '未知错误'), { title: '操作失败', tone: 'danger' })
  }
}

onMounted(loadOrders)
</script>
