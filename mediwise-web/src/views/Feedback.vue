<template>
  <div class="page-shell">
    <div class="metric-strip metric-strip-2">
      <div class="metric-item" v-for="s in summary" :key="s.label">
        <span class="metric-value">{{ s.value }}</span>
        <span class="metric-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="反馈列表"
      subtitle="App 用户提交的反馈内容"
      :columns="columns"
      :data="filteredFeedback"
      :show-pagination="false"
    >
      <template #filters>
        <input v-model="searchQuery" type="text" placeholder="搜索内容 / 昵称 / 用户ID…" class="filter-input" />
      </template>

      <template #cell-content="{ row }">
        <div class="feedback-title-cell">
          <span class="feedback-title" @click="openDetail(row)">{{ preview(row.content) }}</span>
          <span class="feedback-id">#{{ row.id }}</span>
        </div>
      </template>

      <template #cell-nickName="{ row }">
        <span>{{ row.nickName || row.userId || '-' }}</span>
      </template>

      <template #cell-actions="{ row }">
        <button class="icon-btn" title="查看详情" @click="openDetail(row)">
          <svg viewBox="0 0 20 20" fill="currentColor"><path d="M10 12a2 2 0 100-4 2 2 0 000 4z"/><path fill-rule="evenodd" d="M.458 10C1.732 5.943 5.522 3 10 3s8.268 2.943 9.542 7c-1.274 4.057-5.064 7-9.542 7S1.732 14.057.458 10zM14 10a4 4 0 11-8 0 4 4 0 018 0z" clip-rule="evenodd"/></svg>
        </button>
      </template>
    </DataTable>

    <Teleport to="body">
      <transition name="modal">
        <div v-if="detailModal" class="modal-overlay" @click.self="detailModal = false">
          <div class="modal modal-lg">
            <div class="modal-header">
              <h3>反馈详情</h3>
              <button class="modal-close" @click="detailModal = false">×</button>
            </div>
            <div class="modal-body" v-if="selectedFeedback">
              <div class="detail-meta">
                <div class="detail-user">
                  <div class="user-avatar-sm">{{ (selectedFeedback.nickName || selectedFeedback.userId || '?')[0] }}</div>
                  <div>
                    <span class="detail-user-name">{{ selectedFeedback.nickName || '未设置昵称' }}</span>
                    <span class="detail-time">{{ selectedFeedback.userId }} · {{ selectedFeedback.createdAt }}</span>
                  </div>
                </div>
              </div>
              <p class="detail-content">{{ selectedFeedback.content }}</p>
            </div>
            <div class="modal-footer">
              <button class="btn btn-ghost" @click="detailModal = false">关闭</button>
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
import { get } from '@/utils/request'

const feedback = ref([])
const searchQuery = ref('')
const detailModal = ref(false)
const selectedFeedback = ref(null)

const summary = computed(() => [
  { label: '总反馈', value: feedback.value.length },
  { label: '今日', value: feedback.value.filter(f => isToday(f.createdAt) || isToday(f.date)).length }
])

const columns = [
  { key: 'id', label: '编号', width: '80px' },
  { key: 'content', label: '反馈内容' },
  { key: 'nickName', label: '用户', width: '140px' },
  { key: 'userId', label: '用户 ID', width: '160px' },
  { key: 'createdAt', label: '时间', width: '180px' },
  { key: 'actions', label: '操作', width: '70px' }
]

const filteredFeedback = computed(() =>
  feedback.value.filter(f => {
    if (!searchQuery.value) return true
    const q = searchQuery.value.toLowerCase()
    return (f.content || '').toLowerCase().includes(q)
      || (f.nickName || '').toLowerCase().includes(q)
      || (f.userId || '').toLowerCase().includes(q)
  })
)

function preview(text) {
  const t = (text || '').trim()
  if (!t) return '（空）'
  return t.length > 48 ? `${t.slice(0, 48)}…` : t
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

function openDetail(row) {
  selectedFeedback.value = row
  detailModal.value = true
}

onMounted(async () => {
  try {
    feedback.value = await get('/admin/feedbacks')
  } catch (e) {
    console.error('加载反馈失败:', e)
  }
})
</script>

<style scoped>
.metric-strip-2 {
  grid-template-columns: repeat(2, 1fr);
}

.feedback-title-cell { display: flex; flex-direction: column; gap: 2px; }
.feedback-title {
  font-weight: 600;
  color: var(--text-primary);
  cursor: pointer;
}
.feedback-title:hover { color: var(--primary-dark); }
.feedback-id { font-size: 0.75rem; color: var(--text-tertiary); }

.detail-meta { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
.detail-user { display: flex; align-items: center; gap: 10px; }
.user-avatar-sm {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
}
.detail-user-name { display: block; font-weight: 600; }
.detail-time { display: block; font-size: 0.78rem; color: var(--text-tertiary); margin-top: 2px; }
.detail-content {
  margin: 0;
  white-space: pre-wrap;
  line-height: 1.6;
  color: var(--text-primary);
}
</style>
