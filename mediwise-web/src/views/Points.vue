<template>
  <div class="page-shell">
    <!-- 顶部 4 列临床指标卡 -->
    <section class="page-metrics" aria-label="积分概览">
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
      title="用户积分台账"
      subtitle="查看全部用户钱包余额；支持人工调整积分与查询明细流水"
      :columns="columns"
      :data="paginatedRows"
      :show-pagination="true"
      :current-page="currentPage"
      :page-size="pageSize"
      :total="filteredRows.length"
      @page-change="currentPage = $event"
    >
      <template #actions>
        <button type="button" class="btn btn-secondary" :disabled="loading" @click="loadWallets">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" width="15" height="15" aria-hidden="true">
            <path d="M16 10a6 6 0 11-1.75-4.25L16 7.5M16 3.5v4h-4" />
          </svg>
          {{ loading ? '刷新中…' : '刷新数据' }}
        </button>
      </template>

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
              placeholder="搜索账号 / 昵称 / 手机号 / 用户 ID…"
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
            :options="statusOptions"
            aria-label="按用户状态筛选"
          />
        </div>
      </template>

      <template #cell-nickName="{ row }">
        <div class="user-cell">
          <div class="user-avatar">{{ (row.nickName || row.account || '?')[0] }}</div>
          <div class="user-meta">
            <span class="user-name">{{ row.nickName || '未设置昵称' }}</span>
            <span class="user-id">{{ row.userId }}</span>
          </div>
        </div>
      </template>

      <template #cell-account="{ value }">
        <span class="mono-text">{{ value || '-' }}</span>
      </template>

      <template #cell-phone="{ value }">
        <span class="mono-text">{{ value || '-' }}</span>
      </template>

      <template #cell-pointsBalance="{ value }">
        <span class="points-balance">{{ value ?? 0 }}</span>
      </template>

      <template #cell-status="{ value }">
        <span class="pill-badge" :class="value === 'active' ? 'pill-badge--mint' : 'pill-badge--neutral'">
          <span class="pill-dot" aria-hidden="true"></span>
          {{ value === 'active' ? '正常' : '已禁用' }}
        </span>
      </template>

      <template #cell-walletUpdatedAt="{ value }">
        <span class="mono-text">{{ formatTime(value) }}</span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button type="button" class="icon-btn" title="调整积分" @click="openAdjust(row)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M10 4v12M4 10h12" />
            </svg>
          </button>
          <button type="button" class="icon-btn" title="查看流水" @click="openLogs(row)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M5 3.5h10A1.5 1.5 0 0116.5 5v10a1.5 1.5 0 01-1.5 1.5H5A1.5 1.5 0 013.5 15V5A1.5 1.5 0 015 3.5z" />
              <path d="M7 8h6M7 12h4" />
            </svg>
          </button>
        </div>
      </template>
    </DataTable>

    <!-- 调整积分弹窗 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showAdjust" class="modal-overlay" @click.self="showAdjust = false">
          <div class="modal">
            <div class="modal-header">
              <div>
                <h3>调整用户积分</h3>
                <p class="modal-sub">变动将实时写入用户钱包并生成后台调整流水</p>
              </div>
              <button type="button" class="modal-close" aria-label="关闭弹窗" @click="showAdjust = false">×</button>
            </div>
            <div class="modal-body">
              <div class="target-card">
                <div>
                  <p class="target-card__name">{{ adjustTarget?.nickName || '未设置昵称' }}</p>
                  <p class="target-card__account">账号：{{ adjustTarget?.account || '-' }}</p>
                </div>
                <div class="target-card__balance">
                  <span>当前余额</span>
                  <strong>{{ adjustTarget?.pointsBalance ?? 0 }} 分</strong>
                </div>
              </div>

              <div class="form-grid">
                <div class="form-group full">
                  <label>积分变动 <span class="required">*</span></label>
                  <input
                    v-model.number="adjustForm.points"
                    type="number"
                    class="form-input"
                    placeholder="正数增加，负数扣除"
                  />
                  <span class="form-hint">输入正数增加积分，输入负数扣除积分</span>
                </div>
                <div class="form-group full">
                  <label>调整原因 <span class="required">*</span></label>
                  <input v-model="adjustForm.reason" type="text" class="form-input" placeholder="例如：活动奖励 / 异常退回" />
                </div>
              </div>
              <p v-if="adjustMsg" class="msg" :class="adjustMsgType">{{ adjustMsg }}</p>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn btn-ghost" @click="showAdjust = false">取消</button>
              <button type="button" class="btn btn-primary" :disabled="adjusting" @click="submitAdjust">
                {{ adjusting ? '提交中…' : '确认调整' }}
              </button>
            </div>
          </div>
        </div>
      </transition>
    </Teleport>

    <!-- 积分流水弹窗 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showLogs" class="modal-overlay" @click.self="showLogs = false">
          <div class="modal modal-lg">
            <div class="modal-header">
              <div>
                <h3>积分明细流水</h3>
                <p class="modal-sub">{{ logsTarget?.nickName || logsTarget?.account || logsTarget?.userId }}</p>
              </div>
              <button type="button" class="modal-close" aria-label="关闭弹窗" @click="showLogs = false">×</button>
            </div>
            <div class="modal-body">
              <p v-if="logsLoading" class="hint">正在加载流水记录…</p>
              <p v-else-if="!logs.length" class="hint">该用户暂无积分变动流水</p>
              <div v-else class="log-table-wrap">
                <table class="log-table">
                  <thead>
                    <tr>
                      <th>变动时间</th>
                      <th>类型</th>
                      <th>积分变动</th>
                      <th>业务来源</th>
                      <th>说明</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="log in logs" :key="log.id">
                      <td class="mono-text">{{ formatTime(log.createdAt) }}</td>
                      <td>{{ logTypeLabel(log.type) }}</td>
                      <td>
                        <span class="delta-badge" :class="log.delta >= 0 ? 'delta-plus' : 'delta-minus'">
                          {{ log.delta >= 0 ? '+' : '' }}{{ log.delta }}
                        </span>
                      </td>
                      <td>{{ sourceLabel(log.source) }}</td>
                      <td>{{ log.reason || log.refId || '-' }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn btn-ghost" @click="showLogs = false">关闭</button>
            </div>
          </div>
        </div>
      </transition>
    </Teleport>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted } from 'vue'
import DataTable from '../components/DataTable.vue'
import SegmentedControl from '../components/SegmentedControl.vue'
import { get, post } from '@/utils/request'
import { alertDialog, toast } from '@/utils/dialog'
import { ERROR_MESSAGES, toErrorMessage } from '@/utils/errorMessage'

const rows = ref([])
const loading = ref(false)
const searchQuery = ref('')
const statusFilter = ref('')
const currentPage = ref(1)
const pageSize = 10

const statusOptions = [
  { value: '', label: '全部' },
  { value: 'active', label: '正常' },
  { value: 'disabled', label: '已禁用' }
]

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
    { key: 'users', label: '用户总数', value: list.length, sub: '已统计账号', tone: 'blue' },
    { key: 'points', label: '积分总量', value: totalPoints, sub: '全平台流通积分', tone: 'mint' },
    { key: 'wallets', label: '已开通钱包', value: list.filter(r => r.walletExists).length, sub: '存在钱包记录', tone: 'navy' },
    { key: 'zero', label: '零积分用户', value: list.filter(r => !r.pointsBalance).length, sub: '余额为 0', tone: 'amber' }
  ]
})

const columns = [
  { key: 'nickName', label: '用户信息', width: '210px' },
  { key: 'account', label: '登录账号', width: '130px' },
  { key: 'phone', label: '手机号', width: '130px' },
  { key: 'pointsBalance', label: '积分余额', width: '110px' },
  { key: 'status', label: '账号状态', width: '100px' },
  { key: 'walletUpdatedAt', label: '最近更新', width: '170px' },
  { key: 'actions', label: '操作', width: '96px' }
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

const paginatedRows = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredRows.value.slice(start, start + pageSize)
})

watch([searchQuery, statusFilter], () => {
  currentPage.value = 1
})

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
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.POINTS_LIST_FAILED), { title: '加载失败', tone: 'danger' })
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
    adjustMsg.value = '积分变动值不能为 0'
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
    adjustMsg.value = toErrorMessage(e, ERROR_MESSAGES.ADJUST_FAILED)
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
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.POINTS_LOGS_FAILED), { title: '加载失败', tone: 'danger' })
  } finally {
    logsLoading.value = false
  }
}

onMounted(loadWallets)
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
  width: 340px;
  min-width: 280px;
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

.user-cell {
  display: flex;
  align-items: center;
  gap: 11px;
}

.user-avatar {
  width: 36px;
  height: 36px;
  border-radius: 9px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  font-size: 0.88rem;
  color: var(--primary-dark);
  background: var(--primary-ghost);
  border: 1px solid rgba(20, 130, 245, 0.14);
}

.user-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.user-name {
  font-weight: 600;
  color: var(--text-heading);
}

.user-id {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.72rem;
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 150px;
}

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--text-secondary);
}

.points-balance {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 6px;
  background: var(--accent-soft);
  color: var(--text-mint);
  font-family: 'Outfit', sans-serif;
  font-size: 0.86rem;
  font-weight: 700;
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

.pill-badge--neutral {
  background: var(--bg-muted);
  color: var(--text-secondary);
}

.modal-sub {
  margin: 3px 0 0;
  font-size: 0.78rem;
  color: var(--text-tertiary);
  font-weight: 400;
}

.target-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  margin-bottom: 16px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: var(--bg-root);
}

.target-card__name {
  margin: 0;
  font-weight: 600;
  color: var(--text-heading);
  font-size: 0.9rem;
}

.target-card__account {
  margin: 2px 0 0;
  font-size: 0.78rem;
  color: var(--text-tertiary);
}

.target-card__balance {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.target-card__balance span {
  font-size: 0.72rem;
  color: var(--text-tertiary);
}

.target-card__balance strong {
  font-family: 'Outfit', sans-serif;
  font-size: 1.05rem;
  color: var(--text-mint);
}

.required {
  color: var(--danger);
}

.form-hint {
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

.msg {
  margin: 12px 0 0;
  padding: 10px 12px;
  border-radius: 8px;
  font-size: 0.84rem;
}

.msg.error {
  background: rgba(217, 62, 62, 0.08);
  color: var(--text-red);
}

.hint {
  margin: 0;
  padding: 32px 0;
  text-align: center;
  color: var(--text-tertiary);
  font-size: 0.86rem;
}

.log-table-wrap {
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  overflow: hidden;
}

.log-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.84rem;
}

.log-table thead {
  background: var(--bg-root);
}

.log-table th,
.log-table td {
  padding: 10px 12px;
  text-align: left;
  border-bottom: 1px solid var(--border-light);
}

.log-table tbody tr:last-child td {
  border-bottom: none;
}

.log-table th {
  color: var(--text-tertiary);
  font-weight: 600;
  font-size: 0.76rem;
}

.delta-badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 6px;
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.delta-plus {
  background: var(--accent-soft);
  color: var(--text-mint);
}

.delta-minus {
  background: rgba(217, 62, 62, 0.08);
  color: var(--text-red);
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
