<template>
  <div class="page-shell">
    <div class="metric-strip">
      <div class="metric-item" v-for="s in summary" :key="s.label">
        <span class="metric-value">{{ s.value }}</span>
        <span class="metric-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="用户积分"
      subtitle="查看全部用户钱包余额；可调整积分或查看流水"
      :columns="columns"
      :data="filteredRows"
      :show-pagination="false"
    >
      <template #actions>
        <button class="btn btn-secondary" :disabled="loading" @click="loadWallets">
          {{ loading ? '刷新中…' : '刷新' }}
        </button>
      </template>

      <template #filters>
        <input
          v-model="searchQuery"
          type="text"
          placeholder="搜索账号 / 昵称 / 手机 / 用户 ID…"
          class="filter-input"
        />
        <select v-model="statusFilter" class="filter-select">
          <option value="">全部状态</option>
          <option value="active">正常</option>
          <option value="disabled">禁用</option>
        </select>
      </template>

      <template #cell-nickName="{ row }">
        <div class="user-cell">
          <div class="user-avatar">{{ (row.nickName || row.account || '?')[0] }}</div>
          <div class="user-meta">
            <span class="user-name">{{ row.nickName || '未设置' }}</span>
            <span class="user-id">{{ row.userId }}</span>
          </div>
        </div>
      </template>

      <template #cell-account="{ value }">
        <span>{{ value || '-' }}</span>
      </template>

      <template #cell-phone="{ value }">
        <span>{{ value || '-' }}</span>
      </template>

      <template #cell-pointsBalance="{ value }">
        <span class="points-tag">{{ value ?? 0 }}</span>
      </template>

      <template #cell-status="{ value }">
        <span class="status-badge" :class="value === 'active' ? 'active' : 'inactive'">
          {{ value === 'active' ? '正常' : '禁用' }}
        </span>
      </template>

      <template #cell-walletUpdatedAt="{ value }">
        <span>{{ formatTime(value) }}</span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button class="icon-btn" title="调整积分" @click="openAdjust(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path d="M10 3a1 1 0 011 1v5h5a1 1 0 110 2h-5v5a1 1 0 11-2 0v-5H4a1 1 0 110-2h5V4a1 1 0 011-1z"/></svg>
          </button>
          <button class="icon-btn" title="查看流水" @click="openLogs(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M4 4a2 2 0 012-2h8a2 2 0 012 2v12a1 1 0 01-1.447.894L10 14.118l-4.553 2.776A1 1 0 014 16V4zm2-1a1 1 0 00-1 1v10.382l3.553-2.164a1 1 0 01.894 0L14 14.382V4a1 1 0 00-1-1H6z" clip-rule="evenodd"/></svg>
          </button>
        </div>
      </template>
    </DataTable>

    <!-- 调整积分 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showAdjust" class="modal-overlay" @click.self="showAdjust = false">
          <div class="modal">
            <div class="modal-header">
              <h3>调整积分</h3>
              <button class="modal-close" @click="showAdjust = false">×</button>
            </div>
            <div class="modal-body">
              <p class="kb-tip">
                {{ adjustTarget?.nickName || '用户' }}
                · {{ adjustTarget?.account || '-' }}
                · 当前 {{ adjustTarget?.pointsBalance ?? 0 }} 分
              </p>
              <div class="form-grid">
                <div class="form-group full">
                  <label>积分变动 <span class="required">*</span></label>
                  <input
                    v-model.number="adjustForm.points"
                    type="number"
                    class="form-input"
                    placeholder="正数增加，负数扣除"
                  />
                  <span class="form-hint">正数为增加，负数为扣除</span>
                </div>
                <div class="form-group full">
                  <label>调整原因 <span class="required">*</span></label>
                  <input v-model="adjustForm.reason" type="text" class="form-input" placeholder="请填写原因" />
                </div>
              </div>
              <p v-if="adjustMsg" class="msg" :class="adjustMsgType">{{ adjustMsg }}</p>
            </div>
            <div class="modal-footer">
              <button class="btn btn-ghost" @click="showAdjust = false">取消</button>
              <button class="btn btn-primary" :disabled="adjusting" @click="submitAdjust">
                {{ adjusting ? '提交中…' : '确认调整' }}
              </button>
            </div>
          </div>
        </div>
      </transition>
    </Teleport>

    <!-- 积分流水 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showLogs" class="modal-overlay" @click.self="showLogs = false">
          <div class="modal modal-lg">
            <div class="modal-header">
              <h3>积分流水 · {{ logsTarget?.nickName || logsTarget?.account || logsTarget?.userId }}</h3>
              <button class="modal-close" @click="showLogs = false">×</button>
            </div>
            <div class="modal-body">
              <p v-if="logsLoading" class="hint">加载中…</p>
              <p v-else-if="!logs.length" class="hint">暂无流水</p>
              <table v-else class="log-table">
                <thead>
                  <tr>
                    <th>时间</th>
                    <th>类型</th>
                    <th>变动</th>
                    <th>来源</th>
                    <th>说明</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="log in logs" :key="log.id">
                    <td>{{ formatTime(log.createdAt) }}</td>
                    <td>{{ logTypeLabel(log.type) }}</td>
                    <td :class="log.delta >= 0 ? 'delta-plus' : 'delta-minus'">
                      {{ log.delta >= 0 ? '+' : '' }}{{ log.delta }}
                    </td>
                    <td>{{ sourceLabel(log.source) }}</td>
                    <td>{{ log.reason || log.refId || '-' }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="modal-footer">
              <button class="btn btn-ghost" @click="showLogs = false">关闭</button>
            </div>
          </div>
        </div>
      </transition>
    </Teleport>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import DataTable from '../components/DataTable.vue'
import { get, post } from '@/utils/request'
import { alertDialog, toast } from '@/utils/dialog'

const rows = ref([])
const loading = ref(false)
const searchQuery = ref('')
const statusFilter = ref('')

const showAdjust = ref(false)
const adjustTarget = ref(null)
const adjustForm = ref({ points: 0, reason: '' })
const adjusting = ref(false)
const adjustMsg = ref('')
const adjustMsgType = ref('')

const showLogs = ref(false)
const logsTarget = ref(null)
const logs = ref([])
const logsLoading = ref(false)

const summary = computed(() => {
  const list = rows.value
  const totalPoints = list.reduce((s, r) => s + (r.pointsBalance || 0), 0)
  return [
    { label: '用户数', value: list.length },
    { label: '积分总量', value: totalPoints },
    { label: '有钱包', value: list.filter(r => r.walletExists).length },
    { label: '零积分', value: list.filter(r => !r.pointsBalance).length }
  ]
})

const columns = [
  { key: 'nickName', label: '用户', width: '200px' },
  { key: 'account', label: '登录账号', width: '120px' },
  { key: 'phone', label: '手机号', width: '120px' },
  { key: 'pointsBalance', label: '积分余额', width: '100px' },
  { key: 'status', label: '状态', width: '80px' },
  { key: 'walletUpdatedAt', label: '钱包更新', width: '160px' },
  { key: 'actions', label: '操作', width: '100px' }
]

const filteredRows = computed(() =>
  rows.value.filter(r => {
    if (statusFilter.value && r.status !== statusFilter.value) return false
    const q = searchQuery.value.trim().toLowerCase()
    if (!q) return true
    return [r.nickName, r.account, r.phone, r.userId]
      .some(v => (v || '').toLowerCase().includes(q))
  })
)

function formatTime(v) {
  if (!v) return '-'
  const s = String(v).replace('T', ' ')
  return s.length > 19 ? s.slice(0, 19) : s
}

function logTypeLabel(t) {
  return { earn: '获得', spend: '消耗', admin_adjust: '后台调整' }[t] || t || '-'
}

function sourceLabel(s) {
  const map = {
    admin_adjust: '后台调整',
    takeMedicine: '服药打卡',
    mallOrder: '商城兑换',
    register: '注册赠送'
  }
  return map[s] || s || '-'
}

async function loadWallets() {
  loading.value = true
  try {
    rows.value = (await get('/admin/points/wallets')) || []
  } catch (e) {
    console.error(e)
    await alertDialog('加载积分列表失败: ' + (e.message || '未知错误'), { title: '加载失败', tone: 'danger' })
  } finally {
    loading.value = false
  }
}

function openAdjust(row) {
  adjustTarget.value = row
  adjustForm.value = { points: 0, reason: '' }
  adjustMsg.value = ''
  showAdjust.value = true
}

async function submitAdjust() {
  if (!adjustTarget.value?.userId) return
  if (!adjustForm.value.points || adjustForm.value.points === 0) {
    adjustMsg.value = '积分值不能为 0'
    adjustMsgType.value = 'error'
    return
  }
  if (!adjustForm.value.reason?.trim()) {
    adjustMsg.value = '请填写调整原因'
    adjustMsgType.value = 'error'
    return
  }
  adjusting.value = true
  adjustMsg.value = ''
  try {
    await post('/admin/points/adjust', {
      userId: adjustTarget.value.userId,
      points: adjustForm.value.points,
      reason: adjustForm.value.reason.trim()
    })
    showAdjust.value = false
    toast('积分已调整', { tone: 'success' })
    await loadWallets()
  } catch (e) {
    adjustMsg.value = e.message || '调整失败'
    adjustMsgType.value = 'error'
  } finally {
    adjusting.value = false
  }
}

async function openLogs(row) {
  logsTarget.value = row
  logs.value = []
  showLogs.value = true
  logsLoading.value = true
  try {
    logs.value = (await get('/admin/points/logs', { userId: row.userId })) || []
  } catch (e) {
    showLogs.value = false
    await alertDialog('加载流水失败: ' + (e.message || '未知错误'), { title: '加载失败', tone: 'danger' })
  } finally {
    logsLoading.value = false
  }
}

onMounted(loadWallets)
</script>

<style scoped>
.user-cell { display: flex; align-items: center; gap: 10px; }
.user-avatar {
  width: 34px; height: 34px; border-radius: 8px; flex-shrink: 0;
  display: flex; align-items: center; justify-content: center;
  font-weight: 600; font-size: 0.88rem;
  color: var(--primary-dark); background: var(--primary-ghost);
}
.user-meta { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.user-name { font-weight: 600; color: var(--text-primary); }
.user-id {
  font-size: 0.72rem; color: var(--text-tertiary);
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 150px;
}

.points-tag {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 6px;
  font-size: 0.86rem;
  font-weight: 600;
  background: var(--accent-soft, rgba(31, 168, 154, 0.12));
  color: #0F7A6E;
}

.kb-tip {
  margin: 0 0 14px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  font-size: 0.84rem;
  line-height: 1.45;
}
.required { color: #EF4444; }
.form-hint { font-size: 0.78rem; color: var(--text-tertiary); margin-top: 4px; }
.form-grid { display: grid; grid-template-columns: 1fr; gap: 14px; }
.form-group { display: flex; flex-direction: column; gap: 6px; }
.form-group.full { grid-column: 1 / -1; }
.form-group label { font-size: 0.82rem; font-weight: 600; color: var(--text-secondary); }

.msg {
  margin: 12px 0 0;
  padding: 10px 12px;
  border-radius: 8px;
  font-size: 0.84rem;
}
.msg.error { background: rgba(224, 69, 69, 0.1); color: #C03535; }
.hint { margin: 0; color: var(--text-tertiary); font-size: 0.86rem; }

.log-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.84rem;
}
.log-table th,
.log-table td {
  padding: 8px 10px;
  text-align: left;
  border-bottom: 1px solid var(--border-light);
}
.log-table th {
  color: var(--text-tertiary);
  font-weight: 600;
  font-size: 0.78rem;
}
.delta-plus { color: #059669; font-weight: 600; }
.delta-minus { color: #C03535; font-weight: 600; }
</style>
