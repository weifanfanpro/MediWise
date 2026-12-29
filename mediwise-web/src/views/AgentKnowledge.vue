<template>
  <div class="page-shell knowledge-page">
    <!-- 顶部向量库服务状态横幅 -->
    <section class="status-card" :class="statusTone" aria-label="知识库服务状态">
      <div class="status-main">
        <span class="status-dot" aria-hidden="true"></span>
        <div class="status-copy">
          <div class="status-head">
            <p class="status-title">{{ statusTitle }}</p>
            <div v-if="status" class="status-checks">
              <span class="check-chip" :class="{ ok: status.agentEnabled }">Agent</span>
              <span class="check-chip" :class="{ ok: status.ragEnabled }">RAG</span>
              <span class="check-chip" :class="{ ok: status.embeddingConfigured }">Embedding</span>
              <span class="check-chip" :class="{ ok: status.qdrantReachable }">Qdrant</span>
            </div>
          </div>
          <p class="status-desc">{{ statusDesc }}</p>
        </div>
      </div>
      <button type="button" class="btn btn-secondary btn-sm" :disabled="loadingStatus" @click="loadStatus">
        <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" width="14" height="14" aria-hidden="true">
          <path d="M16 10a6 6 0 11-1.75-4.25L16 7.5M16 3.5v4h-4" />
        </svg>
        {{ loadingStatus ? '检查中…' : '刷新状态' }}
      </button>
    </section>

    <!-- 指标卡 -->
    <section class="page-metrics" aria-label="知识库统计">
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

    <!-- 操作结果 / 错误横幅 -->
    <transition name="fade-banner">
      <div v-if="saveHint" class="banner banner--info" role="status">
        <span class="banner__text">{{ saveHint }}</span>
        <button type="button" class="banner__close" aria-label="关闭提示" @click="saveHint = ''">×</button>
      </div>
    </transition>
    <transition name="fade-banner">
      <div v-if="statusError || docsError" class="banner banner--error" role="alert">
        <span class="banner__text">{{ statusError || docsError }}</span>
        <button type="button" class="banner__close" aria-label="关闭错误" @click="statusError = ''; docsError = ''">×</button>
      </div>
    </transition>

    <DataTable
      title="非结构化知识文档"
      subtitle="专用于健康科普、症状问答、用药指南与 PDF 说明书的语义检索（RAG）；具体药品说明由药品库 MySQL 直查"
      :columns="columns"
      :data="paginatedDocs"
      :show-pagination="true"
      :current-page="currentPage"
      :page-size="pageSize"
      :total="docRows.length"
      @page-change="currentPage = $event"
    >
      <template #actions>
        <button type="button" class="btn btn-secondary" :disabled="loadingDocs" @click="loadDocs">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" width="15" height="15" aria-hidden="true">
            <path d="M16 10a6 6 0 11-1.75-4.25L16 7.5M16 3.5v4h-4" />
          </svg>
          {{ loadingDocs ? '刷新中…' : '刷新列表' }}
        </button>
        <button type="button" class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" width="15" height="15" aria-hidden="true">
            <path d="M10 4v12M4 10h12" />
          </svg>
          录入文档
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
              placeholder="搜索标题 / 来源 / 文档 ID…"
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

          <div class="kb-type-filter">
            <select v-model="kbTypeFilter" class="form-input type-select" aria-label="按知识分类筛选">
              <option value="">全部类型</option>
              <option v-for="t in kbTypeOptions" :key="t.value" :value="t.value">{{ t.label }}</option>
            </select>
          </div>
        </div>
      </template>

      <template #cell-title="{ row }">
        <div class="doc-name-cell">
          <span class="doc-name">{{ row.title }}</span>
          <span class="doc-sub mono-sub">{{ row.docId }}</span>
        </div>
      </template>

      <template #cell-kbType="{ value }">
        <span class="category-tag" :title="value">{{ kbTypeLabel(value) }}</span>
      </template>

      <template #cell-source="{ value }">
        <span class="source-text">{{ value || '-' }}</span>
      </template>

      <template #cell-chunkCount="{ value }">
        <span class="chunk-num">{{ value ?? 0 }}</span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button
            type="button"
            class="icon-btn danger"
            title="从知识库删除"
            :disabled="deletingId === row.docId"
            @click="deleteDoc(row)"
          >
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M4.5 6h11M8 6V4.5A1.5 1.5 0 019.5 3h1A1.5 1.5 0 0112 4.5V6m-6 0l.7 9.5A1.5 1.5 0 008.2 17h3.6a1.5 1.5 0 001.5-1.5L14 6" />
            </svg>
          </button>
        </div>
      </template>
    </DataTable>

    <!-- 录入非结构化文档弹窗 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="closeModal">
          <div class="modal modal-lg">
            <div class="modal-header">
              <div>
                <h3>录入知识文档</h3>
                <p class="modal-sub">长文本将自动按段落/句子分块并保留重叠，仅写入向量库供健康问答 RAG 检索</p>
              </div>
              <button type="button" class="modal-close" aria-label="关闭弹窗" @click="closeModal">×</button>
            </div>
            <div class="modal-body">
              <section class="form-section">
                <h4 class="form-section__title">文档信息</h4>
                <div class="form-grid">
                  <div class="form-group">
                    <label>文档标题 <span class="required">*</span></label>
                    <input v-model="form.title" type="text" class="form-input" placeholder="例如：儿童感冒家庭护理指南" />
                  </div>
                  <div class="form-group">
                    <label>知识分类/类型 <span class="required">*</span></label>
                    <select v-model="form.kbType" class="form-input">
                      <option v-for="t in kbTypeOptions" :key="t.value" :value="t.value">{{ t.label }}</option>
                    </select>
                  </div>
                  <div class="form-group full">
                    <label>来源</label>
                    <input v-model="form.source" type="text" class="form-input" placeholder="例如：健康科普专栏 / 医学指南名称 / manual" />
                  </div>
                </div>
              </section>

              <section class="form-section">
                <h4 class="form-section__title">正文内容</h4>
                <div class="form-grid">
                  <div class="form-group full">
                    <label>长文本正文 <span class="required">*</span></label>
                    <textarea
                      v-model="form.content"
                      rows="11"
                      class="form-input textarea"
                      placeholder="粘贴健康科普、用药指南或说明书正文（支持 PDF 提取后的文本）。系统将按段落自动分块并保留适当重叠。"
                    />
                  </div>
                </div>
              </section>

              <p v-if="ingestMsg" class="modal-msg" :class="{ error: ingestFailed }">{{ ingestMsg }}</p>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn btn-ghost" @click="closeModal">取消</button>
              <button type="button" class="btn btn-primary" :disabled="ingesting" @click="saveKnowledge">
                {{ ingesting ? '分块写入中…' : '写入知识库' }}
              </button>
            </div>
          </div>
        </div>
      </transition>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import DataTable from '../components/DataTable.vue'
import { get, post, del } from '../utils/request'
import { confirmDialog, alertDialog, toast } from '../utils/dialog'
import { ERROR_MESSAGES, toErrorMessage } from '../utils/errorMessage'

const kbTypeOptions = [
  { value: 'health_guide', label: '健康指南' },
  { value: 'symptom_qa', label: '症状问答' },
  { value: 'drug_label_pdf', label: '说明书 PDF/长文' }
]

const status = ref(null)
const statusError = ref('')
const loadingStatus = ref(false)

const showModal = ref(false)
const form = reactive({ title: '', kbType: 'health_guide', source: 'manual', content: '' })
const ingesting = ref(false)
const ingestMsg = ref('')
const ingestFailed = ref(false)

const saveHint = ref('')
const docs = ref([])
const loadingDocs = ref(false)
const docsError = ref('')
const searchQuery = ref('')
const kbTypeFilter = ref('')
const currentPage = ref(1)
const pageSize = 10
const deletingId = ref('')

const summary = computed(() => {
  const totalDocs = docs.value.length
  const totalChunks = docs.value.reduce((s, d) => s + (d.chunkCount || 0), 0)
  const typeCount = new Set(docs.value.map(d => d.kbType).filter(Boolean)).size
  return [
    { key: 'docs', label: '知识文档', value: totalDocs, sub: '已入库非结构化文档', tone: 'blue' },
    { key: 'chunks', label: '分块总数', value: totalChunks, sub: '可检索向量分块', tone: 'mint' },
    { key: 'types', label: '知识类型', value: typeCount, sub: '指南 / 症状 / 说明书', tone: 'navy' }
  ]
})

const columns = [
  { key: 'title', label: '标题' },
  { key: 'kbType', label: '知识分类', width: '150px' },
  { key: 'source', label: '来源', width: '170px' },
  { key: 'chunkCount', label: '分块数', width: '88px' },
  { key: 'actions', label: '操作', width: '76px' }
]

const docRows = computed(() => {
  const q = searchQuery.value.trim().toLowerCase()
  return docs.value.filter(d => {
    if (kbTypeFilter.value && d.kbType !== kbTypeFilter.value) return false
    if (!q) return true
    return [d.title, d.source, d.docId, kbTypeLabel(d.kbType)]
      .some(v => (v || '').toLowerCase().includes(q))
  })
})

const paginatedDocs = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return docRows.value.slice(start, start + pageSize)
})

watch([searchQuery, kbTypeFilter], () => {
  currentPage.value = 1
})

const ready = computed(() => {
  const s = status.value
  return !!(s?.agentEnabled && s?.ragEnabled && s?.qdrantReachable && s?.embeddingConfigured)
})
const statusTone = computed(() => (!status.value ? 'tone-idle' : ready.value ? 'tone-ok' : 'tone-warn'))
const statusTitle = computed(() => {
  if (!status.value) return '正在检查知识库服务…'
  return ready.value ? '健康问答向量库服务运行正常' : '知识库服务暂不可用'
})
const statusDesc = computed(() => {
  const s = status.value
  if (!s) return '正在探测 Agent、RAG、向量模型与 Qdrant 连接状态'
  if (ready.value) return '向量库专用于健康科普、症状问答与非结构化指南检索；药品说明咨询直接读取药品库 MySQL，实时生效'
  const reasons = []
  if (!s.agentEnabled) reasons.push('Agent 未开启')
  if (!s.ragEnabled) reasons.push('知识检索未开启（关闭时健康问答将使用默认提示词回答）')
  if (!s.embeddingConfigured) reasons.push('向量模型未配置')
  if (!s.qdrantReachable) reasons.push('向量库连不上')
  return reasons.length ? `提示：${reasons.join('、')}` : '请检查服务配置后刷新'
})

function kbTypeLabel(v) {
  const hit = kbTypeOptions.find(t => t.value === v)
  if (hit) return hit.label
  return v || '未分类'
}

function openAdd() {
  Object.assign(form, { title: '', kbType: 'health_guide', source: 'manual', content: '' })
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
    statusError.value = toErrorMessage(e, ERROR_MESSAGES.STATUS_LOAD_FAILED)
  } finally {
    loadingStatus.value = false
  }
}

async function loadDocs() {
  loadingDocs.value = true
  docsError.value = ''
  try {
    const list = (await get('/admin/agent/knowledge/docs', null, { timeout: 60000 })) || []
    docs.value = list.map(d => ({
      ...d,
      id: d.docId,
      title: d.title || '未命名文档',
      kbType: d.kbType || '',
      chunkCount: d.chunkCount ?? 0
    }))
  } catch (e) {
    docsError.value = toErrorMessage(e, ERROR_MESSAGES.DOCS_LOAD_FAILED)
    docs.value = []
  } finally {
    loadingDocs.value = false
  }
}

async function deleteDoc(row) {
  const title = row.title || row.docId
  const ok = await confirmDialog(`确定从知识库删除「${title}」及其全部分块？此操作不可恢复。`, {
    title: '删除知识文档',
    tone: 'danger',
    confirmText: '删除'
  })
  if (!ok) return
  deletingId.value = row.docId
  saveHint.value = ''
  try {
    const res = await del('/admin/agent/knowledge/docs', { docId: row.docId })
    saveHint.value = `已删除「${title}」` + (res?.deleted ? `（${res.deleted} 个分块）` : '')
    toast('已从知识库删除', { tone: 'success' })
    await Promise.all([loadStatus(), loadDocs()])
  } catch (e) {
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.DELETE_FAILED), { title: '删除失败', tone: 'danger' })
  } finally {
    deletingId.value = ''
  }
}

async function saveKnowledge() {
  if (!form.title?.trim()) {
    ingestMsg.value = '请填写文档标题'
    ingestFailed.value = true
    return
  }
  if (!form.content?.trim()) {
    ingestMsg.value = '请填写正文内容'
    ingestFailed.value = true
    return
  }
  ingesting.value = true
  ingestMsg.value = ''
  ingestFailed.value = false
  try {
    const payload = {
      title: form.title.trim(),
      kbType: form.kbType,
      source: form.source?.trim() || 'manual',
      content: form.content.trim()
    }
    const res = await post('/admin/agent/knowledge/ingest/text', payload, { timeout: 180000 })
    const title = res?.title || form.title.trim()
    showModal.value = false
    saveHint.value = `已保存「${title}」，自动切分为 ${res?.chunkCount ?? '-'} 个分块`
    toast('知识文档已写入向量库', { tone: 'success' })
    await Promise.all([loadStatus(), loadDocs()])
  } catch (e) {
    ingestFailed.value = true
    ingestMsg.value = toErrorMessage(e, ERROR_MESSAGES.SAVE_FAILED)
  } finally {
    ingesting.value = false
  }
}

onMounted(() => {
  loadStatus()
  loadDocs()
})
</script>

<style scoped>
/* ─── 向量库状态横幅 ─── */
.status-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 16px 20px;
  border: 1px solid var(--border-light);
  border-left: 3px solid var(--text-tertiary);
  border-radius: var(--radius-lg);
  background: var(--bg-card);
  box-shadow: var(--shadow-sm);
}

.status-card.tone-ok {
  border-left-color: var(--accent);
}

.status-card.tone-warn {
  border-left-color: var(--accent-amber);
}

.status-main {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  min-width: 0;
}

.status-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  margin-top: 6px;
  flex-shrink: 0;
  background: var(--text-tertiary);
}

.tone-ok .status-dot {
  background: var(--accent);
  box-shadow: 0 0 0 4px var(--accent-soft);
}

.tone-warn .status-dot {
  background: var(--accent-amber);
  box-shadow: 0 0 0 4px var(--accent-amber-soft);
}

.status-copy {
  min-width: 0;
}

.status-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.status-title {
  margin: 0;
  font-size: 0.94rem;
  font-weight: 600;
  color: var(--text-heading);
}

.status-checks {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.check-chip {
  padding: 1px 7px;
  border-radius: 4px;
  background: var(--bg-muted);
  color: var(--text-tertiary);
  font-family: 'Outfit', sans-serif;
  font-size: 0.72rem;
  font-weight: 500;
}

.check-chip.ok {
  background: var(--accent-soft);
  color: var(--text-mint);
}

.status-desc {
  margin: 4px 0 0;
  font-size: 0.82rem;
  color: var(--text-secondary);
  line-height: 1.45;
}

/* ─── 指标卡 ─── */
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

/* ─── 提示横幅 ─── */
.banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 11px 16px;
  border-radius: var(--radius-md);
  font-size: 0.85rem;
}

.banner--info {
  border: 1px solid rgba(20, 130, 245, 0.2);
  background: var(--primary-ghost);
  color: var(--text-heading);
}

.banner--error {
  border: 1px solid rgba(217, 62, 62, 0.24);
  background: rgba(217, 62, 62, 0.06);
  color: var(--text-red);
}

.banner__text {
  flex: 1;
  line-height: 1.45;
}

.banner__close {
  border: none;
  background: transparent;
  color: inherit;
  opacity: 0.65;
  font-size: 1.15rem;
  line-height: 1;
  padding: 2px 6px;
  border-radius: 6px;
}

.banner__close:hover {
  opacity: 1;
  background: rgba(11, 36, 71, 0.06);
}

/* ─── 筛选栏 ─── */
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

.type-select {
  width: 180px;
  height: 36px;
}

/* ─── 表格单元格 ─── */
.doc-name-cell {
  display: flex;
  flex-direction: column;
  gap: 3px;
  max-width: 380px;
}

.doc-name {
  font-weight: 600;
  color: var(--text-heading);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.doc-sub {
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

.mono-sub {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.72rem;
}

.category-tag {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 6px;
  background: var(--accent-soft);
  color: var(--text-mint);
  font-size: 0.78rem;
  font-weight: 500;
  white-space: nowrap;
}

.source-text {
  color: var(--text-secondary);
  font-size: 0.83rem;
}

.chunk-num {
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  color: var(--text-heading);
  font-variant-numeric: tabular-nums;
}

/* ─── 弹窗分区 ─── */
.modal-sub {
  margin: 3px 0 0;
  font-size: 0.78rem;
  color: var(--text-tertiary);
  font-weight: 400;
}

.form-section {
  padding-top: 16px;
  margin-top: 16px;
  border-top: 1px solid var(--border-light);
}

.form-section:first-of-type {
  padding-top: 0;
  margin-top: 0;
  border-top: none;
}

.form-section__title {
  margin: 0 0 12px;
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--text-heading);
}

.form-input.textarea {
  resize: vertical;
  min-height: 120px;
  line-height: 1.6;
}

.required {
  color: var(--danger);
}

.modal-msg {
  margin: 14px 0 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  font-size: 0.84rem;
}

.modal-msg.error {
  background: rgba(217, 62, 62, 0.08);
  color: var(--text-red);
}

.fade-banner-enter-active { transition: all 0.2s var(--ease-out); }
.fade-banner-leave-active { transition: all 0.14s var(--ease-out); }
.fade-banner-enter-from,
.fade-banner-leave-to { opacity: 0; transform: translateY(-4px); }

@media (max-width: 900px) {
  .page-metrics {
    grid-template-columns: 1fr;
  }
  .status-card {
    flex-direction: column;
    align-items: flex-start;
  }
  .search-box {
    width: 100%;
    min-width: 0;
  }
}
</style>
