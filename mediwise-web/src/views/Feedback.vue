<template>
  <div class="page-shell">
    <!-- 顶部 3 列临床指标卡 -->
    <section class="page-metrics page-metrics--3" aria-label="反馈概览">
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
      title="用户反馈工单"
      subtitle="收集并查看 App 端用户提交的用药建议与问题反馈"
      :columns="columns"
      :data="paginatedFeedback"
      :show-pagination="true"
      :current-page="currentPage"
      :page-size="pageSize"
      :total="filteredFeedback.length"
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
              placeholder="搜索反馈内容 / 用户昵称 / 用户 ID…"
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
            v-model="rangeFilter"
            :options="rangeOptions"
            aria-label="按提交时间筛选"
          />
        </div>
      </template>

      <template #cell-id="{ value }">
        <code class="mono-code">#{{ value }}</code>
      </template>

      <template #cell-content="{ row }">
        <button type="button" class="feedback-preview" @click="openDetail(row)">
          {{ preview(row.content) }}
        </button>
      </template>

      <template #cell-nickName="{ row }">
        <div class="user-cell">
          <div class="user-avatar">{{ (row.nickName || row.userId || '?')[0] }}</div>
          <span class="user-name">{{ row.nickName || '未设置昵称' }}</span>
        </div>
      </template>

      <template #cell-userId="{ value }">
        <span class="mono-text">{{ value || '-' }}</span>
      </template>

      <template #cell-createdAt="{ value }">
        <span class="mono-text">{{ formatTime(value) }}</span>
      </template>

      <template #cell-actions="{ row }">
        <button type="button" class="icon-btn" title="查看反馈详情" @click="openDetail(row)">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
            <path d="M2.5 10s3-5.5 7.5-5.5S17.5 10 17.5 10s-3 5.5-7.5 5.5S2.5 10 2.5 10z" />
            <circle cx="10" cy="10" r="2.2" />
          </svg>
        </button>
      </template>
    </DataTable>

    <!-- 反馈详情弹窗 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="detailModal" class="modal-overlay" @click.self="detailModal = false">
          <div class="modal modal-lg">
            <div class="modal-header">
              <div>
                <h3>反馈详情</h3>
                <p class="modal-sub">工单编号 #{{ selectedFeedback?.id }}</p>
              </div>
              <button type="button" class="modal-close" aria-label="关闭弹窗" @click="detailModal = false">×</button>
            </div>
            <div v-if="selectedFeedback" class="modal-body">
              <div class="detail-meta-card">
                <div class="detail-user">
                  <div class="user-avatar-lg">{{ (selectedFeedback.nickName || selectedFeedback.userId || '?')[0] }}</div>
                  <div>
                    <span class="detail-user-name">{{ selectedFeedback.nickName || '未设置昵称' }}</span>
                    <span class="detail-time">用户 ID：{{ selectedFeedback.userId || '-' }}</span>
                  </div>
                </div>
                <span class="detail-date">{{ formatTime(selectedFeedback.createdAt) }}</span>
              </div>
              <div class="detail-content-box">
                <p class="detail-content">{{ selectedFeedback.content }}</p>
              </div>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn btn-primary" @click="detailModal = false">我知道了</button>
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
import { get } from '@/utils/request'
import { ERROR_MESSAGES, toErrorMessage } from '@/utils/errorMessage'

const feedback = ref([])
const searchQuery = ref('')
const rangeFilter = ref('')
const currentPage = ref(1)
const pageSize = 10
const detailModal = ref(false)
const selectedFeedback = ref(null)

const rangeOptions = [
  { value: '', label: '全部时间' },
  { value: 'today', label: '今日' },
  { value: 'week', label: '近 7 天' }
]

const summary = computed(() => {
  const total = feedback.value.length
  const todayCount = feedback.value.filter(f => isToday(f.createdAt) || isToday(f.date)).length
  const weekCount = feedback.value.filter(f => isWithinDays(f.createdAt || f.date, 7)).length
  return [
    { key: 'total', label: '累计反馈', value: total, sub: '全部历史工单', tone: 'blue' },
    { key: 'today', label: '今日新增', value: todayCount, sub: '当天提交记录', tone: 'mint' },
    { key: 'week', label: '近 7 天反馈', value: weekCount, sub: '近期活跃反馈', tone: 'navy' }
  ]
})

const columns = [
  { key: 'id', label: '编号', width: '90px' },
  { key: 'content', label: '反馈内容' },
  { key: 'nickName', label: '提交用户', width: '160px' },
  { key: 'userId', label: '用户 ID', width: '160px' },
  { key: 'createdAt', label: '提交时间', width: '175px' },
  { key: 'actions', label: '操作', width: '76px' }
]

const filteredFeedback = computed(() =>
  feedback.value.filter(f => {
    if (rangeFilter.value === 'today' && !isToday(f.createdAt || f.date)) return false
    if (rangeFilter.value === 'week' && !isWithinDays(f.createdAt || f.date, 7)) return false
    if (!searchQuery.value) return true
    const q = searchQuery.value.trim().toLowerCase()
    return (f.content || '').toLowerCase().includes(q)
      || (f.nickName || '').toLowerCase().includes(q)
      || (f.userId || '').toLowerCase().includes(q)
  })
)

const paginatedFeedback = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredFeedback.value.slice(start, start + pageSize)
})

watch([searchQuery, rangeFilter], () => {
  currentPage.value = 1
})

function preview(text) {
  const t = (text || '').trim()
  if (!t) return '（空内容）'
  return t.length > 52 ? `${t.slice(0, 52)}…` : t
}

function formatTime(v) {
  if (!v) return '-'
  const s = String(v).replace('T', ' ')
  return s.length > 19 ? s.slice(0, 19) : s
}

function isToday(v) {
  if (!v) return false
  const d = String(v).slice(0, 10)
  const today = new Date()
  const y = today.getFullYear()
  const m = String(today.getMonth() + 1).padStart(2, '0')
  const day = String(today.getDate()).padStart(2, '0')
  return d === `${y}-${m}-${day}`
}

function isWithinDays(v, days) {
  if (!v) return false
  const ts = Date.parse(String(v).replace(' ', 'T'))
  if (Number.isNaN(ts)) return false
  return Date.now() - ts <= days * 24 * 60 * 60 * 1000
}

function openDetail(row) {
  selectedFeedback.value = row
  detailModal.value = true
}

onMounted(async () => {
  try {
    feedback.value = await get('/admin/feedbacks')
  } catch (e) {
    console.error('加载反馈失败:', e)
    toast(toErrorMessage(e, ERROR_MESSAGES.LOAD_FAILED), { tone: 'danger' })
  }
})
</script>

<style scoped>
.page-metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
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

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--text-secondary);
}

.feedback-preview {
  border: none;
  background: transparent;
  padding: 0;
  text-align: left;
  font-size: 0.88rem;
  font-weight: 500;
  color: var(--text-heading);
  line-height: 1.45;
  transition: color var(--duration-fast);
}

.feedback-preview:hover {
  color: var(--primary-dark);
}

.user-cell {
  display: flex;
  align-items: center;
  gap: 9px;
}

.user-avatar {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  font-size: 0.82rem;
  color: var(--primary-dark);
  background: var(--primary-ghost);
}

.user-name {
  font-weight: 500;
  color: var(--text-heading);
}

.modal-sub {
  margin: 3px 0 0;
  font-size: 0.78rem;
  color: var(--text-tertiary);
  font-weight: 400;
}

.detail-meta-card {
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

.detail-user {
  display: flex;
  align-items: center;
  gap: 10px;
}

.user-avatar-lg {
  width: 38px;
  height: 38px;
  border-radius: 9px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  border: 1px solid rgba(20, 130, 245, 0.14);
  display: grid;
  place-items: center;
  font-family: 'Outfit', sans-serif;
  font-weight: 700;
}

.detail-user-name {
  display: block;
  font-weight: 600;
  color: var(--text-heading);
  font-size: 0.9rem;
}

.detail-time {
  display: block;
  font-size: 0.76rem;
  color: var(--text-tertiary);
  margin-top: 2px;
}

.detail-date {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.78rem;
  color: var(--text-tertiary);
}

.detail-content-box {
  padding: 16px 18px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: var(--bg-card);
}

.detail-content {
  margin: 0;
  white-space: pre-wrap;
  line-height: 1.7;
  color: var(--text-heading);
  font-size: 0.92rem;
}

@media (max-width: 900px) {
  .page-metrics {
    grid-template-columns: 1fr;
  }
  .search-box {
    width: 100%;
    min-width: 0;
  }
}
</style>
