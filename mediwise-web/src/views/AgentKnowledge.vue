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

    <!-- 3 列临床指标卡 -->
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
      title="向量库知识文档"
      subtitle="展示依尼问答向量库全量已录入文档；支持按来源筛选与手动录入"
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
          录入知识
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
              placeholder="搜索商品名 / 通用名 / 批准文号 / 文档 ID…"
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
            v-model="sourceFilter"
            :options="sourceOptions"
            aria-label="按来源筛选"
          />
        </div>
      </template>

      <template #cell-displayName="{ row }">
        <div class="doc-name-cell">
          <span class="doc-name">{{ row.displayName }}</span>
          <span v-if="row.genericName && row.genericName !== row.displayName" class="doc-sub">{{ row.genericName }}</span>
        </div>
      </template>

      <template #cell-approvalNumber="{ value }">
        <code class="mono-code">{{ value || '-' }}</code>
      </template>

      <template #cell-chunkCount="{ value }">
        <span class="chunk-num">{{ value ?? 0 }}</span>
      </template>

      <template #cell-libraryId="{ value }">
        <span v-if="value != null" class="lib-tag">ID {{ value }}</span>
        <span v-else class="muted-dash">-</span>
      </template>

      <template #cell-source="{ value }">
        <span class="pill-badge" :class="value === 'manual' ? 'pill-badge--blue' : 'pill-badge--mint'">
          <span class="pill-dot" aria-hidden="true"></span>
          {{ sourceLabel(value) }}
        </span>
      </template>

      <template #cell-docId="{ value }">
        <span class="doc-id" :title="value">{{ value }}</span>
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

    <!-- 录入药品知识弹窗 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="closeModal">
          <div class="modal modal-lg">
            <div class="modal-header">
              <div>
                <h3>录入药品知识</h3>
                <p class="modal-sub">系统将按结构化文本写入向量库，并可同步标记药品库状态</p>
              </div>
              <button type="button" class="modal-close" aria-label="关闭弹窗" @click="closeModal">×</button>
            </div>
            <div class="modal-body">
              <!-- 分区 1：关联与同步 -->
              <section class="form-section">
                <h4 class="form-section__title">关联与同步</h4>
                <div class="form-grid">
                  <div class="form-group full sync-box">
                    <label class="sync-toggle">
                      <input v-model="syncToLibrary" type="checkbox" :disabled="form.libraryId != null" />
                      <span>同时录入药品库</span>
                    </label>
                    <span v-if="form.libraryId != null" class="sync-hint">已关联药品库条目，写入后将自动同步标记</span>
                    <span v-else class="sync-hint">勾选后会先新增药品库记录，再写入向量知识库</span>
                  </div>
                  <div class="form-group full">
                    <label>关联已有药品库（可选）</label>
                    <select v-model="form.libraryId" class="form-input" @change="onPickLibrary">
                      <option :value="null">不关联，仅写入知识库</option>
                      <option v-for="d in libraryOptions" :key="d.id" :value="d.id">
                        {{ d.tradeName || d.genericName || ('#' + d.id) }}
                        {{ d.status === 'in_kb' ? '（已在库）' : '' }}
                      </option>
                    </select>
                  </div>
                </div>
              </section>

              <!-- 分区 2：基础信息 -->
              <section class="form-section">
                <h4 class="form-section__title">基础信息</h4>
                <div class="form-grid">
                  <div class="form-group">
                    <label>药品商品名称 <span class="required">*</span></label>
                    <input v-model="form.tradeName" type="text" class="form-input" placeholder="例如：感康" />
                  </div>
                  <div class="form-group">
                    <label>药品通用名称</label>
                    <input v-model="form.genericName" type="text" class="form-input" placeholder="例如：复方氨酚烷胺片" />
                  </div>
                  <div class="form-group">
                    <label>批准文号 <span class="required">*</span></label>
                    <input
                      v-model="form.approvalNumber"
                      type="text"
                      class="form-input"
                      placeholder="例如：国药准字H200xxxxx"
                      @input="syncFromApproval"
                    />
                  </div>
                  <div class="form-group">
                    <label>生产单位</label>
                    <input v-model="form.manufacturer" type="text" class="form-input" placeholder="输入生产企业名称" />
                  </div>
                  <div class="form-group">
                    <label>自动识别分类</label>
                    <input :value="form.category || '根据批准文号自动识别'" type="text" class="form-input" disabled />
                  </div>
                  <div class="form-group">
                    <label>是否国药</label>
                    <input :value="form.isNationalDrug ? '是（国药准字）' : '否'" type="text" class="form-input" disabled />
                  </div>
                </div>
              </section>

              <!-- 分区 3：用法用量 -->
              <section class="form-section">
                <h4 class="form-section__title">用法用量</h4>
                <div class="form-grid">
                  <div class="form-group full">
                    <label>适应症</label>
                    <textarea v-model="form.indication" rows="2" class="form-input textarea" placeholder="适应症说明" />
                  </div>
                  <div class="form-group full">
                    <label>用法用量摘要</label>
                    <textarea v-model="form.dosageSummary" rows="2" class="form-input textarea" placeholder="用法用量摘要" />
                  </div>
                  <div class="form-group">
                    <label>每日次数</label>
                    <input v-model.number="form.dailyFrequency" type="number" min="1" class="form-input" />
                  </div>
                  <div class="form-group">
                    <label>单次用量描述</label>
                    <input v-model="form.doseText" type="text" class="form-input" placeholder="例如：每次 1 片" />
                  </div>
                  <div class="form-group">
                    <label>药品总量</label>
                    <input v-model="form.totalAmountText" type="text" class="form-input" placeholder="例如：24 片" />
                  </div>
                  <div class="form-group">
                    <label>用药方式</label>
                    <select v-model="form.usageMethod" class="form-input">
                      <option value="">未指定</option>
                      <option v-for="u in usageOptions" :key="u.value" :value="u.value">{{ u.label }}</option>
                    </select>
                  </div>
                  <div class="form-group">
                    <label>能否量化</label>
                    <select v-model="form.isQuantifiable" class="form-input">
                      <option :value="true">能</option>
                      <option :value="false">不能</option>
                    </select>
                  </div>
                  <div class="form-group">
                    <label>餐时</label>
                    <select v-model="form.mealTiming" class="form-input">
                      <option value="">未指定</option>
                      <option value="before">餐前</option>
                      <option value="after">餐后</option>
                      <option value="empty">空腹</option>
                      <option value="none">不限</option>
                    </select>
                  </div>
                  <div class="form-group full">
                    <label>建议使用时段</label>
                    <SuggestedSlotsPicker v-model="form.suggestedSlots" />
                  </div>
                </div>
              </section>

              <!-- 分区 4：安全警示与补充正文 -->
              <section class="form-section">
                <h4 class="form-section__title">安全警示与补充正文</h4>
                <div class="form-grid">
                  <div class="form-group full">
                    <label>注意事项</label>
                    <textarea v-model="form.warnings" rows="2" class="form-input textarea" />
                  </div>
                  <div class="form-group full">
                    <label>禁忌</label>
                    <textarea v-model="form.contraindications" rows="2" class="form-input textarea" />
                  </div>
                  <div class="form-group full">
                    <label>补充正文（可选）</label>
                    <textarea
                      v-model="form.extraContent"
                      rows="4"
                      class="form-input textarea"
                      placeholder="说明书原文补充，可与上方字段一起写入向量库"
                    />
                  </div>
                </div>
              </section>

              <p v-if="ingestMsg" class="modal-msg" :class="{ error: ingestFailed }">{{ ingestMsg }}</p>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn btn-ghost" @click="closeModal">取消</button>
              <button type="button" class="btn btn-primary" :disabled="ingesting" @click="saveKnowledge">
                {{ ingesting ? '写入中…' : '写入知识库' }}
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
import SegmentedControl from '../components/SegmentedControl.vue'
import SuggestedSlotsPicker from '../components/SuggestedSlotsPicker.vue'
import { get, post, del } from '../utils/request'
import { confirmDialog, alertDialog, toast } from '../utils/dialog'
import { ERROR_MESSAGES, toErrorMessage } from '../utils/errorMessage'

const usageOptions = [
  { value: 'oral', label: '口服' },
  { value: 'topical', label: '外用' },
  { value: 'eye', label: '滴眼' },
  { value: 'nose', label: '滴鼻' },
  { value: 'inhalation', label: '吸入' },
  { value: 'injection', label: '注射' },
  { value: 'other', label: '其他' }
]
const letterCategory = {
  H: '化学药品', Z: '中成药', S: '生物制品', J: '进口药品',
  B: '保健药品', T: '体外诊断试剂', F: '药用辅料'
}

const sourceOptions = [
  { value: '', label: '全部来源' },
  { value: 'library', label: '药品库同步' },
  { value: 'manual', label: '手动录入' }
]

const status = ref(null)
const statusError = ref('')
const loadingStatus = ref(false)
const libraryOptions = ref([])

const syncToLibrary = ref(false)
const showModal = ref(false)
const emptyForm = {
  libraryId: null,
  tradeName: '',
  genericName: '',
  approvalNumber: '',
  manufacturer: '',
  indication: '',
  dosageSummary: '',
  dailyFrequency: null,
  doseText: '',
  totalAmountText: '',
  usageMethod: '',
  isQuantifiable: false,
  mealTiming: '',
  suggestedSlots: '',
  warnings: '',
  contraindications: '',
  category: '',
  isNationalDrug: false,
  extraContent: ''
}
const form = reactive({ ...emptyForm })
const ingesting = ref(false)
const ingestMsg = ref('')
const ingestFailed = ref(false)

const saveHint = ref('')
const docs = ref([])
const loadingDocs = ref(false)
const docsError = ref('')
const searchQuery = ref('')
const sourceFilter = ref('')
const currentPage = ref(1)
const pageSize = 10
const deletingId = ref('')

const summary = computed(() => {
  const totalDocs = docs.value.length
  const totalChunks = docs.value.reduce((s, d) => s + (d.chunkCount || 0), 0)
  const linkedCount = docs.value.filter(d => d.libraryId != null).length
  return [
    { key: 'docs', label: '向量库文档', value: totalDocs, sub: '已入库药品条目', tone: 'blue' },
    { key: 'chunks', label: '切分块总数', value: totalChunks, sub: '可检索文本分段', tone: 'mint' },
    { key: 'linked', label: '关联药品库', value: linkedCount, sub: '已与标准库绑定', tone: 'navy' }
  ]
})

const columns = [
  { key: 'displayName', label: '药品名称', width: '200px' },
  { key: 'approvalNumber', label: '批准文号', width: '175px' },
  { key: 'chunkCount', label: '块数', width: '76px' },
  { key: 'libraryId', label: '关联药品库', width: '112px' },
  { key: 'source', label: '录入来源', width: '124px' },
  { key: 'docId', label: '文档 ID' },
  { key: 'actions', label: '操作', width: '76px' }
]

const docRows = computed(() => {
  const q = searchQuery.value.trim().toLowerCase()
  return docs.value.filter(d => {
    if (sourceFilter.value === 'manual' && d.source !== 'manual') return false
    if (sourceFilter.value === 'library' && d.source === 'manual') return false
    if (!q) return true
    return [d.displayName, d.tradeName, d.genericName, d.approvalNumber, d.docId]
      .some(v => (v || '').toLowerCase().includes(q))
  })
})

const paginatedDocs = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return docRows.value.slice(start, start + pageSize)
})

watch([searchQuery, sourceFilter], () => {
  currentPage.value = 1
})

const ready = computed(() => {
  const s = status.value
  return !!(s?.agentEnabled && s?.ragEnabled && s?.qdrantReachable && s?.embeddingConfigured)
})
const statusTone = computed(() => (!status.value ? 'tone-idle' : ready.value ? 'tone-ok' : 'tone-warn'))
const statusTitle = computed(() => {
  if (!status.value) return '正在检查知识库服务…'
  return ready.value ? '依尼知识库服务运行正常' : '知识库服务暂不可用'
})
const statusDesc = computed(() => {
  const s = status.value
  if (!s) return '正在探测 Agent、RAG、向量模型与 Qdrant 连接状态'
  if (ready.value) return '向量库检索链路就绪；录入新知识时可选择是否同步写入标准药品库'
  const reasons = []
  if (!s.agentEnabled) reasons.push('Agent 未开启')
  if (!s.ragEnabled) reasons.push('知识检索未开启')
  if (!s.embeddingConfigured) reasons.push('向量模型未配置')
  if (!s.qdrantReachable) reasons.push('向量库连不上')
  return reasons.length ? `异常项：${reasons.join('、')}` : '请检查服务配置后刷新'
})

function sourceLabel(v) {
  if (v === 'library_batch') return '药品库批量'
  if (v === 'manual') return '手动录入'
  if (v === 'library') return '药品库'
  return v || '-'
}

function syncFromApproval() {
  const text = form.approvalNumber || ''
  form.isNationalDrug = text.includes('国药准字')
  const m = text.match(/国药准字\s*([A-Za-z])/i)
  if (m) {
    form.category = letterCategory[m[1].toUpperCase()] || '其他'
  } else {
    form.category = text.trim() ? '其他' : ''
  }
}

function onPickLibrary() {
  const id = form.libraryId
  if (id == null) return
  const row = libraryOptions.value.find(d => d.id === id)
  if (!row) return
  Object.assign(form, {
    libraryId: row.id,
    tradeName: row.tradeName || '',
    genericName: row.genericName || '',
    approvalNumber: row.approvalNumber || '',
    manufacturer: row.manufacturer || '',
    indication: row.indication || '',
    dosageSummary: row.dosageSummary || '',
    dailyFrequency: row.dailyFrequency ?? null,
    doseText: row.doseText || '',
    totalAmountText: row.totalAmountText || '',
    usageMethod: row.usageMethod || '',
    isQuantifiable: !!row.isQuantifiable,
    mealTiming: row.mealTiming || '',
    suggestedSlots: row.suggestedSlots || '',
    warnings: row.warnings || '',
    contraindications: row.contraindications || '',
    category: row.category || '',
    isNationalDrug: !!row.isNationalDrug
  })
  syncFromApproval()
}

function openAdd() {
  Object.assign(form, { ...emptyForm })
  ingestMsg.value = ''
  ingestFailed.value = false
  showModal.value = true
  loadLibraries()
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
      displayName: d.displayName || d.tradeName || d.genericName || d.docId,
      approvalNumber: d.approvalNumber || '-',
      chunkCount: d.chunkCount ?? 0
    }))
  } catch (e) {
    docsError.value = toErrorMessage(e, ERROR_MESSAGES.DOCS_LOAD_FAILED)
    docs.value = []
  } finally {
    loadingDocs.value = false
  }
}

async function loadLibraries() {
  try {
    libraryOptions.value = (await get('/admin/medicine-library/list')) || []
  } catch (e) {
    console.error(e)
    toast(toErrorMessage(e, ERROR_MESSAGES.LOAD_FAILED), { tone: 'danger' })
  }
}

async function deleteDoc(row) {
  const name = row.displayName || row.tradeName || row.docId
  const ok = await confirmDialog(`确定从知识库删除「${name}」？此操作不可恢复。`, {
    title: '删除知识文档',
    tone: 'danger',
    confirmText: '删除'
  })
  if (!ok) return
  deletingId.value = row.docId
  saveHint.value = ''
  try {
    const res = await del('/admin/agent/knowledge/docs', { docId: row.docId })
    saveHint.value = `已删除「${name}」`
      + (res?.deleted ? `（${res.deleted} 段）` : '')
      + (res?.libraryUnmarked ? '，并已将关联药品库改回「未进知识库」' : '')
    toast('已从知识库删除', { tone: 'success' })
    await loadDocs()
  } catch (e) {
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.DELETE_FAILED), { title: '删除失败', tone: 'danger' })
  } finally {
    deletingId.value = ''
  }
}

async function saveKnowledge() {
  if (!form.tradeName?.trim() && !form.genericName?.trim()) {
    ingestMsg.value = '请填写商品名称或通用名称'
    ingestFailed.value = true
    return
  }
  if (!form.approvalNumber?.trim()) {
    ingestMsg.value = '请填写批准文号'
    ingestFailed.value = true
    return
  }
  syncFromApproval()
  ingesting.value = true
  ingestMsg.value = ''
  ingestFailed.value = false
  try {
    const wantSync = syncToLibrary.value && form.libraryId == null
    const payload = {
      libraryId: form.libraryId || undefined,
      syncToLibrary: wantSync || undefined,
      tradeName: form.tradeName?.trim() || undefined,
      genericName: form.genericName?.trim() || undefined,
      approvalNumber: form.approvalNumber.trim(),
      manufacturer: form.manufacturer?.trim() || undefined,
      indication: form.indication?.trim() || undefined,
      dosageSummary: form.dosageSummary?.trim() || undefined,
      dailyFrequency: form.dailyFrequency || undefined,
      doseText: form.doseText?.trim() || undefined,
      totalAmountText: form.totalAmountText?.trim() || undefined,
      usageMethod: form.usageMethod || undefined,
      isQuantifiable: form.isQuantifiable,
      mealTiming: form.mealTiming || undefined,
      suggestedSlots: form.suggestedSlots?.trim() || undefined,
      warnings: form.warnings?.trim() || undefined,
      contraindications: form.contraindications?.trim() || undefined,
      category: form.category || undefined,
      isNationalDrug: form.isNationalDrug,
      extraContent: form.extraContent?.trim() || undefined,
      source: 'manual'
    }
    const res = await post('/admin/agent/knowledge/ingest/text', payload, { timeout: 120000 })
    const name = res.displayName || form.tradeName || form.genericName
    showModal.value = false
    saveHint.value = `已保存「${name}」（整药一条，含禁忌等全字段）`
      + (res.libraryMarkedInKb ? '，并已同步药品库「已进知识库」' : '')
      + (wantSync ? '（已同时写入药品库）' : '')
    toast('知识已写入向量库', { tone: 'success' })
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
  loadLibraries()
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
  color: var(--brand-navy);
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
  color: #0f8a70;
}

.status-desc {
  margin: 4px 0 0;
  font-size: 0.82rem;
  color: var(--text-secondary);
  line-height: 1.45;
}

/* ─── 3 列指标卡 ─── */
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
.metric-dot--navy { background: var(--brand-navy); }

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
  color: var(--brand-navy);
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
  color: var(--brand-navy);
}

.banner--error {
  border: 1px solid rgba(217, 62, 62, 0.24);
  background: rgba(217, 62, 62, 0.06);
  color: #b82e2e;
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
  background: #ffffff;
  color: var(--brand-navy);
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
  color: var(--brand-navy);
}

/* ─── 表格单元格 ─── */
.doc-name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.doc-name {
  font-weight: 600;
  color: var(--brand-navy);
}

.doc-sub {
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

.mono-code {
  display: inline-block;
  padding: 2px 8px;
  border: 1px solid var(--border-light);
  border-radius: 6px;
  background: var(--bg-root);
  color: var(--brand-navy);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.78rem;
}

.chunk-num {
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  color: var(--brand-navy);
  font-variant-numeric: tabular-nums;
}

.lib-tag {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.76rem;
  font-weight: 500;
}

.muted-dash {
  color: var(--text-tertiary);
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
  color: #0f8a70;
}

.pill-badge--blue {
  background: var(--primary-ghost);
  color: var(--primary-dark);
}

.doc-id {
  display: inline-block;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.76rem;
  color: var(--text-tertiary);
  vertical-align: bottom;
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
  color: var(--brand-navy);
}

.sync-box {
  flex-direction: row !important;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: var(--bg-root);
}

.sync-toggle {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 0.86rem;
  font-weight: 600;
  color: var(--brand-navy);
  cursor: pointer;
}

.sync-toggle input {
  width: 15px;
  height: 15px;
  accent-color: var(--primary);
}

.sync-hint {
  font-size: 0.78rem;
  color: var(--text-tertiary);
}

.form-input.textarea {
  resize: vertical;
  min-height: 64px;
}

.form-input:disabled {
  background: var(--bg-root);
  color: var(--text-secondary);
  cursor: not-allowed;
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
  color: #b82e2e;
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
