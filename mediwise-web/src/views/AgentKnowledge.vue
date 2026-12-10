<template>
  <div class="page-container">
    <!-- 一行状态，不堆 RAG / Qdrant 等术语 -->
    <div class="status-bar stagger-in" :class="statusTone">
      <div class="status-main">
        <span class="status-dot" />
        <div>
          <p class="status-title">{{ statusTitle }}</p>
          <p class="status-desc">{{ statusDesc }}</p>
        </div>
      </div>
      <button class="btn btn-secondary" :disabled="loadingStatus" @click="loadStatus">
        {{ loadingStatus ? '检查中…' : '刷新' }}
      </button>
    </div>
    <p v-if="statusError" class="error-text">{{ statusError }}</p>

    <DataTable
      title="依尼知识库"
      subtitle="把药品说明书内容录入后，用户向依尼提问时会优先参考这些资料"
      :columns="columns"
      :data="recentLogs"
      :show-pagination="false"
    >
      <template #actions>
        <button class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="currentColor" width="16" height="16"><path d="M10 3a1 1 0 011 1v5h5a1 1 0 110 2h-5v5a1 1 0 11-2 0v-5H4a1 1 0 110-2h5V4a1 1 0 011-1z"/></svg>
          录入知识
        </button>
      </template>

      <template #cell-section="{ value }">
        {{ value || '未分类' }}
      </template>

      <template #cell-result="{ row }">
        <span class="status-badge" :class="row.ok ? 'active' : 'inactive'">{{ row.ok ? '已保存' : '失败' }}</span>
      </template>
    </DataTable>

    <!-- 试问：独立一块，避免和表格筛选混在一起 -->
    <section class="probe-card stagger-in">
      <div class="probe-head">
        <h3>试问效果</h3>
        <p>模拟用户提问，看知识库会命中哪些内容（不会真正调用大模型回答）</p>
      </div>
      <div class="probe-row">
        <input
          v-model="searchQuery"
          type="text"
          class="filter-input grow"
          placeholder="例如：阿莫西林饭前还是饭后吃？"
          @keyup.enter="runSearch"
        />
        <input
          v-model="searchDrug"
          type="text"
          class="filter-input narrow"
          placeholder="限定药名（可选）"
        />
        <button class="btn btn-primary" :disabled="searching || !searchQuery.trim()" @click="runSearch">
          {{ searching ? '查询中…' : '试问' }}
        </button>
      </div>
      <p v-if="searchMsg" class="hint-text">{{ searchMsg }}</p>
      <div v-if="hits.length" class="hits-list">
        <div class="hit" v-for="(h, i) in hits" :key="i">
          <div class="hit-meta">
            第 {{ i + 1 }} 条
            <template v-if="h.metadata?.drug_name"> · {{ h.metadata.drug_name }}</template>
            <template v-if="h.metadata?.section"> · {{ h.metadata.section }}</template>
            <template v-if="h.score != null"> · 相关度 {{ formatScore(h.score) }}</template>
          </div>
          <pre class="hit-body">{{ h.content }}</pre>
        </div>
      </div>
    </section>

    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="closeModal">
          <div class="modal modal-lg">
            <div class="modal-header">
              <h3>录入药品知识</h3>
              <button class="modal-close" @click="closeModal">×</button>
            </div>
            <div class="modal-body">
              <p class="modal-tip">
                从说明书里复制一段文字贴进来即可。保存后，依尼回答相关问题时会参考这段内容。
              </p>
              <div class="form-stack">
                <div class="form-group">
                  <label>药品名称 <span class="required">*</span></label>
                  <input
                    v-model="form.drugName"
                    type="text"
                    class="form-input"
                    placeholder="例如：阿莫西林胶囊"
                  />
                  <span class="field-hint">写通用名或商品名均可，方便按药品检索</span>
                </div>
                <div class="form-group">
                  <label>这段内容属于</label>
                  <select v-model="form.section" class="form-input">
                    <option value="">先不分类</option>
                    <option v-for="s in sectionOptions" :key="s" :value="s">{{ s }}</option>
                  </select>
                  <span class="field-hint">可选。分类后更容易按「用法用量 / 禁忌」等命中</span>
                </div>
                <div class="form-group">
                  <label>知识正文 <span class="required">*</span></label>
                  <textarea
                    v-model="form.content"
                    class="form-input textarea"
                    rows="10"
                    placeholder="粘贴说明书原文，例如：&#10;【用法用量】口服。成人一次 0.5g，一日 3 次……&#10;【禁忌】对本品过敏者禁用……"
                  />
                </div>
              </div>
              <p v-if="ingestMsg" class="hint-text" :class="{ error: ingestFailed }">{{ ingestMsg }}</p>
            </div>
            <div class="modal-footer">
              <button class="btn btn-ghost" @click="closeModal">取消</button>
              <button class="btn btn-primary" :disabled="ingesting" @click="saveKnowledge">
                {{ ingesting ? '保存中…' : '保存' }}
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
const emptyForm = { drugName: '', section: '', content: '' }
const form = reactive({ ...emptyForm })
const ingesting = ref(false)
const ingestMsg = ref('')
const ingestFailed = ref(false)

const searchQuery = ref('')
const searchDrug = ref('')
const searching = ref(false)
const searchMsg = ref('')
const hits = ref([])

/** 本页会话内的录入记录（后端暂无知识列表接口） */
const recentLogs = ref([])

const columns = [
  { key: 'time', label: '时间', width: '100px' },
  { key: 'drugName', label: '药品' },
  { key: 'section', label: '内容类型', width: '120px' },
  { key: 'chunkCount', label: '分段数', width: '80px' },
  { key: 'result', label: '状态', width: '80px' }
]

const ready = computed(() => {
  const s = status.value
  return !!(s?.agentEnabled && s?.ragEnabled && s?.qdrantReachable && s?.embeddingConfigured)
})

const statusTone = computed(() => {
  if (!status.value) return 'tone-idle'
  return ready.value ? 'tone-ok' : 'tone-warn'
})

const statusTitle = computed(() => {
  if (!status.value) return '正在检查知识库服务…'
  return ready.value ? '知识库可用' : '知识库暂不可用'
})

const statusDesc = computed(() => {
  const s = status.value
  if (!s) return '请稍候'
  if (ready.value) {
    return `依尼已就绪，可录入说明书内容供问答检索`
  }
  const reasons = []
  if (!s.agentEnabled) reasons.push('Agent 未开启')
  if (!s.ragEnabled) reasons.push('知识检索未开启')
  if (!s.embeddingConfigured) reasons.push('向量模型未配置')
  if (!s.qdrantReachable) reasons.push('向量库连不上')
  return reasons.length ? `原因：${reasons.join('、')}` : '请检查服务配置后刷新'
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
    ingestMsg.value = '请填写药品名称'
    ingestFailed.value = true
    return
  }
  if (!form.content.trim()) {
    ingestMsg.value = '请粘贴知识正文'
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
        source: 'manual',
        content: form.content.trim()
      },
      { timeout: 120000 }
    )
    const now = new Date()
    const time = `${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}`
    recentLogs.value = [
      {
        time,
        drugName: form.drugName.trim(),
        section: form.section || '',
        chunkCount: res.chunkCount,
        ok: true
      },
      ...recentLogs.value
    ].slice(0, 50)
    showModal.value = false
    searchMsg.value = `已保存「${form.drugName.trim()}」，分成 ${res.chunkCount} 段写入知识库`
    await loadStatus()
  } catch (e) {
    ingestFailed.value = true
    ingestMsg.value = e.message || '保存失败'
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
    searchMsg.value = hits.value.length
      ? `找到 ${hits.value.length} 段相关内容`
      : '没有找到相关内容，可换个问法或先录入知识'
  } catch (e) {
    searchMsg.value = e.message || '试问失败'
  } finally {
    searching.value = false
  }
}

function formatScore(v) {
  if (v == null) return '-'
  return Number(v).toFixed(2)
}

onMounted(loadStatus)
</script>

<style scoped>
.page-container { display: flex; flex-direction: column; gap: 20px; }

.status-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 18px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-light);
  background: var(--bg-card);
}
.status-bar.tone-ok { border-color: rgba(16,185,129,0.35); background: rgba(16,185,129,0.06); }
.status-bar.tone-warn { border-color: rgba(245,158,11,0.4); background: rgba(245,158,11,0.08); }
.status-main { display: flex; align-items: flex-start; gap: 12px; min-width: 0; }
.status-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-top: 6px;
  flex-shrink: 0;
  background: #94a3b8;
}
.tone-ok .status-dot { background: #10b981; }
.tone-warn .status-dot { background: #f59e0b; }
.status-title { margin: 0; font-size: 0.95rem; font-weight: 600; color: var(--text-primary); }
.status-desc { margin: 4px 0 0; font-size: 0.82rem; color: var(--text-tertiary); line-height: 1.4; }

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
  white-space: nowrap;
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
  min-width: 160px;
}
.filter-input.grow { flex: 1; min-width: 200px; }
.filter-input.narrow { width: 160px; min-width: 120px; flex: 0 0 auto; }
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

.hint-text { font-size: 13px; color: #475569; margin: 8px 0 0; }
.hint-text.error, .error-text { color: #b91c1c; margin: 0; }

.probe-card {
  background: var(--bg-card);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 18px 20px;
}
.probe-head h3 { margin: 0; font-size: 1rem; font-weight: 600; }
.probe-head p { margin: 6px 0 0; font-size: 0.82rem; color: var(--text-tertiary); }
.probe-row { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 14px; align-items: center; }
.hits-list { margin-top: 14px; display: flex; flex-direction: column; gap: 10px; }
.hit {
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 10px 12px;
  background: #f8fafc;
}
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
.modal.modal-lg { width: 560px; }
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
.modal-body { padding: 20px 24px 24px; }
.modal-tip {
  margin: 0 0 18px;
  padding: 12px 14px;
  border-radius: 10px;
  background: rgba(10, 110, 93, 0.08);
  color: #0f5132;
  font-size: 0.86rem;
  line-height: 1.5;
}
.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 16px 24px;
  border-top: 1px solid var(--border-light);
}
.form-stack { display: flex; flex-direction: column; gap: 16px; }
.form-group { display: flex; flex-direction: column; gap: 6px; }
.form-group label { font-size: 0.82rem; font-weight: 600; color: var(--text-secondary); }
.field-hint { font-size: 0.78rem; color: var(--text-tertiary); line-height: 1.4; }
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
  .status-bar { flex-direction: column; align-items: stretch; }
  .probe-row { flex-direction: column; align-items: stretch; }
  .filter-input.narrow { width: 100%; }
  .modal.modal-lg { width: calc(100vw - 24px); }
}
</style>
