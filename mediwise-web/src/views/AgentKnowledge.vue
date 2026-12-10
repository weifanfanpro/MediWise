<template>
  <div class="page-container">
    <div class="summary-row stagger-in">
      <div class="mini-stat" v-for="s in summary" :key="s.label">
        <span class="mini-stat-value" :style="{ color: s.color }">{{ s.value }}</span>
        <span class="mini-stat-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="依尼知识库"
      subtitle="录入药品说明书片段，写入 Qdrant 向量库供依尼检索"
      :columns="columns"
      :data="recentLogs"
      :show-pagination="false"
    >
      <template #actions>
        <button class="btn btn-secondary" :disabled="loadingStatus" @click="loadStatus">
          {{ loadingStatus ? '刷新中…' : '刷新状态' }}
        </button>
        <button class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="currentColor" width="16" height="16"><path d="M10 3a1 1 0 011 1v5h5a1 1 0 110 2h-5v5a1 1 0 11-2 0v-5H4a1 1 0 110-2h5V4a1 1 0 011-1z"/></svg>
          添加知识
        </button>
      </template>

      <template #filters>
        <input v-model="searchQuery" type="text" placeholder="试检索：用户会怎么问…" class="filter-input" @keyup.enter="runSearch" />
        <input v-model="searchDrug" type="text" placeholder="药名过滤（可选）" class="filter-input narrow" />
        <button class="btn btn-primary" :disabled="searching || !searchQuery.trim()" @click="runSearch">
          {{ searching ? '检索中…' : '试检索' }}
        </button>
      </template>

      <template #cell-result="{ row }">
        <span class="status-badge" :class="row.ok ? 'active' : 'inactive'">{{ row.ok ? '成功' : '失败' }}</span>
      </template>
    </DataTable>

    <p v-if="statusError" class="error-text">{{ statusError }}</p>
    <p v-if="searchMsg" class="hint-text">{{ searchMsg }}</p>

    <div v-if="hits.length" class="hits-panel stagger-in">
      <h3 class="hits-title">检索结果</h3>
      <div class="hit" v-for="(h, i) in hits" :key="i">
        <div class="hit-meta">
          #{{ i + 1 }} · score {{ formatScore(h.score) }}
          · {{ h.metadata?.drug_name || '-' }} / {{ h.metadata?.section || '-' }}
        </div>
        <pre class="hit-body">{{ h.content }}</pre>
      </div>
    </div>

    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="closeModal">
          <div class="modal modal-lg">
            <div class="modal-header">
              <h3>添加知识</h3>
              <button class="modal-close" @click="closeModal">×</button>
            </div>
            <div class="modal-body">
              <div class="form-grid">
                <div class="form-group">
                  <label>药名 <span class="required">*</span></label>
                  <input v-model="form.drugName" type="text" class="form-input" placeholder="如：阿莫西林胶囊" />
                </div>
                <div class="form-group">
                  <label>章节</label>
                  <select v-model="form.section" class="form-input">
                    <option value="">未指定</option>
                    <option v-for="s in sectionOptions" :key="s" :value="s">{{ s }}</option>
                  </select>
                </div>
                <div class="form-group full">
                  <label>来源</label>
                  <input v-model="form.source" type="text" class="form-input" placeholder="manual / 说明书扫描 等" />
                </div>
                <div class="form-group full">
                  <label>正文 <span class="required">*</span></label>
                  <textarea
                    v-model="form.content"
                    class="form-input textarea"
                    rows="10"
                    placeholder="粘贴药品说明书片段（适应症、用法用量、禁忌等）…"
                  />
                </div>
              </div>
              <p v-if="ingestMsg" class="hint-text" :class="{ error: ingestFailed }">{{ ingestMsg }}</p>
            </div>
            <div class="modal-footer">
              <button class="btn btn-ghost" @click="closeModal">取消</button>
              <button class="btn btn-primary" :disabled="ingesting" @click="saveKnowledge">
                {{ ingesting ? '写入中…' : '写入向量库' }}
              </button>
            </div>
          </div>
        </div>
      </transition>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import DataTable from '../components/DataTable.vue'
import { get, post } from '../utils/request'

const sectionOptions = ['适应症', '用法用量', '禁忌', '注意事项', '不良反应', '药物相互作用', '其他']

const status = ref(null)
const statusError = ref('')
const loadingStatus = ref(false)

const showModal = ref(false)
const emptyForm = { drugName: '', section: '', source: 'manual', content: '' }
const form = reactive({ ...emptyForm })
const ingesting = ref(false)
const ingestMsg = ref('')
const ingestFailed = ref(false)

const searchQuery = ref('')
const searchDrug = ref('')
const searching = ref(false)
const searchMsg = ref('')
const hits = ref([])

/** 本页会话内的入库记录（向量库暂无列表 API，先用本地日志便于验收） */
const recentLogs = ref([])

const columns = [
  { key: 'time', label: '时间', width: '160px' },
  { key: 'drugName', label: '药名' },
  { key: 'section', label: '章节', width: '110px' },
  { key: 'chunkCount', label: '切分块数', width: '90px' },
  { key: 'docId', label: 'docId' },
  { key: 'result', label: '结果', width: '80px' }
]

const summary = computed(() => {
  const s = status.value
  const qdrantOk = s?.qdrantReachable
  const ragOk = s?.ragEnabled
  const embOk = s?.embeddingConfigured
  return [
    { label: '机器人', value: s?.agentName || '依尼', color: '#0A6E5D' },
    { label: 'RAG', value: ragOk ? '已启用' : '未启用', color: ragOk ? '#10B981' : '#F59E0B' },
    { label: 'Qdrant', value: qdrantOk ? '可达' : '不可达', color: qdrantOk ? '#10B981' : '#EF4444' },
    { label: 'Embedding', value: embOk ? (s?.embeddingModel || '已配置') : '未配置', color: embOk ? '#3B82F6' : '#F59E0B' }
  ]
})

function openAdd() {
  Object.assign(form, { ...emptyForm })
  ingestMsg.value = ''
  ingestFailed.value = false
  showModal.value = true
}

function closeModal() {
  if (ingesting.value) return
  showModal.value = false
}

async function loadStatus() {
  loadingStatus.value = true
  statusError.value = ''
  try {
    status.value = await get('/admin/agent/knowledge/status')
  } catch (e) {
    statusError.value = e.message || '状态拉取失败'
  } finally {
    loadingStatus.value = false
  }
}

async function saveKnowledge() {
  if (!form.drugName.trim()) {
    ingestMsg.value = '请填写药名'
    ingestFailed.value = true
    return
  }
  if (!form.content.trim()) {
    ingestMsg.value = '请填写正文'
    ingestFailed.value = true
    return
  }
  ingesting.value = true
  ingestMsg.value = ''
  ingestFailed.value = false
  try {
    const res = await post(
      '/admin/agent/knowledge/ingest/text',
      {
        drugName: form.drugName.trim(),
        section: form.section || undefined,
        source: form.source || 'manual',
        content: form.content.trim()
      },
      { timeout: 120000 }
    )
    const now = new Date()
    const time = `${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}:${now.getSeconds().toString().padStart(2, '0')}`
    recentLogs.value = [
      {
        time,
        drugName: form.drugName.trim(),
        section: form.section || '-',
        chunkCount: res.chunkCount,
        docId: res.docId,
        ok: true
      },
      ...recentLogs.value
    ].slice(0, 50)
    ingestMsg.value = `已写入：${res.chunkCount} 块 → ${res.collection}`
    showModal.value = false
    await loadStatus()
  } catch (e) {
    ingestFailed.value = true
    ingestMsg.value = e.message || '入库失败'
  } finally {
    ingesting.value = false
  }
}

async function runSearch() {
  if (!searchQuery.value.trim()) return
  searching.value = true
  searchMsg.value = ''
  hits.value = []
  try {
    hits.value = await post(
      '/admin/agent/knowledge/search',
      {
        query: searchQuery.value.trim(),
        drugName: searchDrug.value.trim() || undefined
      },
      { timeout: 60000 }
    ) || []
    searchMsg.value = hits.value.length ? `命中 ${hits.value.length} 条` : '无命中'
  } catch (e) {
    searchMsg.value = e.message || '检索失败'
  } finally {
    searching.value = false
  }
}

function formatScore(v) {
  if (v == null) return '-'
  return Number(v).toFixed(4)
}

onMounted(loadStatus)
</script>

<style scoped>
.page-container { display: flex; flex-direction: column; gap: 20px; }
.summary-row { display: flex; gap: 14px; }
.mini-stat {
  flex: 1;
  background: var(--bg-card);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.mini-stat-value { font-family: 'Outfit', sans-serif; font-size: 1.5rem; font-weight: 700; }
.mini-stat-label { font-size: 0.82rem; color: var(--text-tertiary); }

.btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 16px;
  border-radius: var(--radius-sm);
  font-size: 0.85rem;
  font-weight: 500;
  border: none;
  transition: all var(--duration-fast);
  cursor: pointer;
}
.btn-primary { background: var(--primary); color: #fff; }
.btn-primary:hover { background: var(--primary-dark); box-shadow: 0 4px 12px rgba(10,110,93,0.25); }
.btn-primary:disabled { opacity: 0.6; cursor: not-allowed; }
.btn-secondary {
  background: var(--bg-root);
  color: var(--text-secondary);
  border: 1px solid var(--border);
}
.btn-secondary:hover { color: var(--primary); border-color: var(--primary); }
.btn-ghost { background: transparent; color: var(--text-secondary); }
.btn-ghost:hover { background: var(--bg-root); }

.filter-input {
  padding: 8px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  font-size: 0.85rem;
  outline: none;
  background: var(--bg-card);
  min-width: 220px;
}
.filter-input.narrow { min-width: 140px; }
.filter-input:focus { border-color: var(--primary); box-shadow: 0 0 0 3px var(--primary-ghost); }

.status-badge {
  display: inline-block;
  padding: 3px 10px;
  border-radius: var(--radius-full);
  font-size: 0.78rem;
  font-weight: 500;
}
.status-badge.active { background: rgba(16,185,129,0.1); color: #059669; }
.status-badge.inactive { background: rgba(239,68,68,0.1); color: #DC2626; }

.hint-text { font-size: 13px; color: #475569; margin: 0; }
.hint-text.error, .error-text { color: #b91c1c; margin: 0; }

.hits-panel {
  background: var(--bg-card);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 16px 18px;
}
.hits-title { margin: 0 0 12px; font-size: 15px; }
.hit {
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 10px 12px;
  background: #f8fafc;
  margin-bottom: 10px;
}
.hit:last-child { margin-bottom: 0; }
.hit-meta { font-size: 12px; color: #64748b; margin-bottom: 6px; }
.hit-body {
  margin: 0;
  white-space: pre-wrap;
  font-size: 13px;
  line-height: 1.5;
  font-family: inherit;
}

.modal-overlay {
  position: fixed;
  inset: 0;
  z-index: 1000;
  background: rgba(0,0,0,0.4);
  backdrop-filter: blur(4px);
  display: flex;
  align-items: center;
  justify-content: center;
}
.modal {
  background: var(--bg-card);
  border-radius: var(--radius-xl);
  width: 480px;
  max-height: 85vh;
  overflow: auto;
  box-shadow: var(--shadow-xl);
}
.modal.modal-lg { width: 640px; }
.modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20px 24px;
  border-bottom: 1px solid var(--border-light);
}
.modal-header h3 { font-size: 1.1rem; font-weight: 600; margin: 0; }
.modal-close {
  width: 32px;
  height: 32px;
  border: none;
  background: var(--bg-root);
  border-radius: 8px;
  font-size: 1.2rem;
  color: var(--text-tertiary);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}
.modal-close:hover { background: var(--danger); color: #fff; }
.modal-body { padding: 24px; }
.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 16px 24px;
  border-top: 1px solid var(--border-light);
}
.form-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.form-group { display: flex; flex-direction: column; gap: 6px; }
.form-group.full { grid-column: 1 / -1; }
.form-group label { font-size: 0.82rem; font-weight: 600; color: var(--text-secondary); }
.required { color: #EF4444; }
.form-input {
  padding: 9px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  font-size: 0.88rem;
  outline: none;
  background: var(--bg-card);
  font: inherit;
}
.form-input:focus { border-color: var(--primary); box-shadow: 0 0 0 3px var(--primary-ghost); }
.form-input.textarea { resize: vertical; min-height: 180px; }

.modal-enter-active { transition: all 0.25s var(--ease-spring); }
.modal-leave-active { transition: all 0.2s var(--ease-out); }
.modal-enter-from { opacity: 0; }
.modal-leave-to { opacity: 0; }
.modal-enter-from .modal { transform: scale(0.92) translateY(16px); }
.modal-leave-to .modal { transform: scale(0.96); }

@media (max-width: 720px) {
  .summary-row { flex-wrap: wrap; }
  .form-grid { grid-template-columns: 1fr; }
  .modal.modal-lg { width: calc(100vw - 24px); }
}
</style>
