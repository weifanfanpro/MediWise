<template>
  <div class="page-container">
    <div class="summary-row stagger-in">
      <div class="mini-stat" v-for="s in summary" :key="s.label">
        <span class="mini-stat-value" :style="{ color: s.color }">{{ s.value }}</span>
        <span class="mini-stat-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="用户反馈"
      subtitle="查看 App 用户提交的反馈内容"
      :columns="columns"
      :data="filteredFeedback"
      :show-pagination="false"
    >
      <template #filters>
        <input v-model="searchQuery" type="text" placeholder="搜索内容 / 昵称 / 用户ID..." class="filter-input" />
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
  { label: '总反馈', value: feedback.value.length, color: '#0A6E5D' },
  { label: '今日', value: feedback.value.filter(f => isToday(f.createdAt) || isToday(f.date)).length, color: '#3B82F6' }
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
.page-container { display: flex; flex-direction: column; gap: 20px; }
.summary-row { display: flex; gap: 14px; }
.mini-stat { flex: 1; background: var(--bg-card); border: 1px solid var(--border-light); border-radius: var(--radius-md); padding: 16px 20px; display: flex; flex-direction: column; gap: 2px; }
.mini-stat-value { font-family: 'Outfit', sans-serif; font-size: 1.5rem; font-weight: 700; }
.mini-stat-label { font-size: 0.82rem; color: var(--text-tertiary); }

.filter-input { padding: 8px 14px; border: 1px solid var(--border); border-radius: var(--radius-sm); font-size: 0.85rem; outline: none; background: var(--bg-card); min-width: 240px; }
.filter-input:focus { border-color: var(--primary); box-shadow: 0 0 0 3px var(--primary-ghost); }

.feedback-title-cell { display: flex; flex-direction: column; gap: 2px; }
.feedback-title { font-weight: 600; color: var(--text-primary); cursor: pointer; }
.feedback-title:hover { color: var(--primary); }
.feedback-id { font-size: 0.75rem; color: var(--text-tertiary); }

.icon-btn { width: 30px; height: 30px; border: none; border-radius: 6px; background: transparent; color: var(--text-tertiary); display: flex; align-items: center; justify-content: center; cursor: pointer; }
.icon-btn:hover { background: var(--bg-root); color: var(--primary); }
.icon-btn svg { width: 16px; height: 16px; }

.btn { display: inline-flex; align-items: center; gap: 6px; padding: 8px 16px; border-radius: var(--radius-sm); font-size: 0.85rem; font-weight: 500; border: none; cursor: pointer; }
.btn-ghost { background: transparent; color: var(--text-secondary); }
.btn-ghost:hover { background: var(--bg-root); }

.modal-overlay { position: fixed; inset: 0; z-index: 1000; background: rgba(0,0,0,0.4); backdrop-filter: blur(4px); display: flex; align-items: center; justify-content: center; }
.modal { background: var(--bg-card); border-radius: var(--radius-xl); width: 480px; max-height: 85vh; overflow: auto; box-shadow: var(--shadow-xl); }
.modal.modal-lg { width: 600px; }
.modal-header { display: flex; align-items: center; justify-content: space-between; padding: 20px 24px; border-bottom: 1px solid var(--border-light); }
.modal-header h3 { font-size: 1.1rem; font-weight: 600; margin: 0; }
.modal-close { width: 32px; height: 32px; border: none; background: var(--bg-root); border-radius: 8px; font-size: 1.2rem; color: var(--text-tertiary); cursor: pointer; }
.modal-close:hover { background: var(--danger); color: #fff; }
.modal-body { padding: 24px; }
.modal-footer { display: flex; justify-content: flex-end; gap: 10px; padding: 16px 24px; border-top: 1px solid var(--border-light); }

.detail-meta { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
.detail-user { display: flex; align-items: center; gap: 10px; }
.user-avatar-sm { width: 36px; height: 36px; border-radius: 50%; background: rgba(10,110,93,0.12); color: #0A6E5D; display: flex; align-items: center; justify-content: center; font-weight: 600; }
.detail-user-name { display: block; font-weight: 600; }
.detail-time { display: block; font-size: 0.78rem; color: var(--text-tertiary); margin-top: 2px; }
.detail-content { margin: 0; white-space: pre-wrap; line-height: 1.6; color: var(--text-primary); }

.modal-enter-active { transition: all 0.25s var(--ease-spring); }
.modal-leave-active { transition: all 0.2s var(--ease-out); }
.modal-enter-from, .modal-leave-to { opacity: 0; }
.modal-enter-from .modal { transform: scale(0.92) translateY(16px); }
</style>
