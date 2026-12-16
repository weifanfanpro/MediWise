<template>
  <div class="page-shell knowledge-page">
    <section class="status-bar panel" :class="statusTone">
      <div class="status-main">
        <span class="status-dot" aria-hidden="true" />
        <div>
          <p class="status-title">{{ statusTitle }}</p>
          <p class="status-desc">{{ statusDesc }}</p>
        </div>
      </div>
      <button type="button" class="btn btn-secondary" :disabled="loadingStatus" @click="loadStatus">
        {{ loadingStatus ? '检查中…' : '刷新状态' }}
      </button>
    </section>
    <p v-if="statusError" class="error-text">{{ statusError }}</p>

    <DataTable
      title="知识库文档"
      subtitle="展示向量库全部已录入文档"
      :columns="columns"
      :data="docRows"
      :show-pagination="false"
    >
      <template #actions>
        <button class="btn btn-secondary" :disabled="loadingDocs" @click="loadDocs">
          {{ loadingDocs ? '刷新中…' : '刷新列表' }}
        </button>
        <button class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="currentColor" width="16" height="16"><path d="M10 3a1 1 0 011 1v5h5a1 1 0 110 2h-5v5a1 1 0 11-2 0v-5H4a1 1 0 110-2h5V4a1 1 0 011-1z"/></svg>
          录入知识
        </button>
      </template>

      <template #filters>
        <input v-model="searchQuery" type="text" placeholder="搜索商品名 / 通用名 / 批准文号…" class="filter-input" />
      </template>

      <template #cell-libraryId="{ value }">
        <span>{{ value != null ? `ID ${value}` : '-' }}</span>
      </template>

      <template #cell-source="{ value }">
        <span class="source-tag">{{ sourceLabel(value) }}</span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button class="icon-btn danger" title="从知识库删除" :disabled="deletingId === row.docId" @click="deleteDoc(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M9 2a1 1 0 00-.894.553L7.382 4H4a1 1 0 000 2v10a2 2 0 002 2h8a2 2 0 002-2V6a1 1 0 100-2h-3.382l-.724-1.447A1 1 0 0011 2H9z" clip-rule="evenodd"/></svg>
          </button>
        </div>
      </template>
    </DataTable>
    <p v-if="saveHint" class="hint-text">{{ saveHint }}</p>
    <p v-if="docsError" class="error-text">{{ docsError }}</p>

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
                填写字段与「药品库」相同。系统会拼成结构化文本写入向量库；若关联了药品库条目或勾选「同时录入药品库」，成功后会同步药品库标记。
              </p>
              <div class="form-grid">
                <div class="form-group full sync-row">
                  <label class="sync-toggle">
                    <input v-model="syncToLibrary" type="checkbox" :disabled="form.libraryId != null" />
                    <span>同时录入药品库</span>
                  </label>
                  <span class="sync-hint" v-if="form.libraryId != null">已关联药品库条目，无需再勾选</span>
                  <span class="sync-hint" v-else>勾选后会先新增药品库再写入知识库</span>
                </div>
                <div class="form-group full">
                  <label>关联药品库（可选）</label>
                  <select v-model="form.libraryId" class="form-input" @change="onPickLibrary">
                    <option :value="null">不关联，仅写入知识库</option>
                    <option v-for="d in libraryOptions" :key="d.id" :value="d.id">
                      {{ d.tradeName || d.genericName || ('#' + d.id) }}
                      {{ d.status === 'in_kb' ? '（已在库）' : '' }}
                    </option>
                  </select>
                </div>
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
                    placeholder="国药准字H…"
                    @input="syncFromApproval"
                  />
                </div>
                <div class="form-group">
                  <label>生产单位</label>
                  <input v-model="form.manufacturer" type="text" class="form-input" />
                </div>
                <div class="form-group">
                  <label>分类</label>
                  <input :value="form.category || '根据批准文号自动识别'" type="text" class="form-input" disabled />
                </div>
                <div class="form-group">
                  <label>是否国药</label>
                  <input :value="form.isNationalDrug ? '是' : '否'" type="text" class="form-input" disabled />
                </div>
                <div class="form-group full">
                  <label>适应症</label>
                  <textarea v-model="form.indication" rows="2" class="form-input textarea" />
                </div>
                <div class="form-group full">
                  <label>用法用量摘要</label>
                  <textarea v-model="form.dosageSummary" rows="2" class="form-input textarea" />
                </div>
                <div class="form-group">
                  <label>每日次数</label>
                  <input v-model.number="form.dailyFrequency" type="number" min="1" class="form-input" />
                </div>
                <div class="form-group">
                  <label>单次用量描述</label>
                  <input v-model="form.doseText" type="text" class="form-input" />
                </div>
                <div class="form-group">
                  <label>药品总量</label>
                  <input v-model="form.totalAmountText" type="text" class="form-input" />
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
                    placeholder="说明书原文补充，可与上方字段一起入库"
                  />
                </div>
              </div>
              <p v-if="ingestMsg" class="hint-text" :class="{ error: ingestFailed }">{{ ingestMsg }}</p>
            </div>
            <div class="modal-footer">
              <button class="btn btn-ghost" @click="closeModal">取消</button>
              <button class="btn btn-primary" :disabled="ingesting" @click="saveKnowledge">
                {{ ingesting ? '保存中…' : '写入知识库' }}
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
import SuggestedSlotsPicker from '../components/SuggestedSlotsPicker.vue'
import { get, post, del } from '../utils/request'
import { confirmDialog, alertDialog, toast } from '../utils/dialog'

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

const status = ref(null)
const statusError = ref('')
const loadingStatus = ref(false)
const libraryOptions = ref([])

/** 列表上方开关：录入时是否同步新建药品库 */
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
const deletingId = ref('')

const columns = [
  { key: 'displayName', label: '药品', width: '180px' },
  { key: 'approvalNumber', label: '批准文号', width: '150px' },
  { key: 'chunkCount', label: '块数', width: '70px' },
  { key: 'libraryId', label: '关联药品库', width: '110px' },
  { key: 'source', label: '来源', width: '100px' },
  { key: 'docId', label: '文档 ID' },
  { key: 'actions', label: '操作', width: '72px' }
]

const docRows = computed(() => {
  const q = searchQuery.value.trim()
  if (!q) return docs.value
  return docs.value.filter(d =>
    [d.displayName, d.tradeName, d.genericName, d.approvalNumber, d.docId]
      .some(v => (v || '').includes(q))
  )
})

const ready = computed(() => {
  const s = status.value
  return !!(s?.agentEnabled && s?.ragEnabled && s?.qdrantReachable && s?.embeddingConfigured)
})
const statusTone = computed(() => (!status.value ? 'tone-idle' : ready.value ? 'tone-ok' : 'tone-warn'))
const statusTitle = computed(() => {
  if (!status.value) return '正在检查知识库服务…'
  return ready.value ? '知识库可用' : '知识库暂不可用'
})
const statusDesc = computed(() => {
  const s = status.value
  if (!s) return '请稍候'
  if (ready.value) return '列表为向量库全量文档；录入时可选择是否同步写入药品库'
  const reasons = []
  if (!s.agentEnabled) reasons.push('Agent 未开启')
  if (!s.ragEnabled) reasons.push('知识检索未开启')
  if (!s.embeddingConfigured) reasons.push('向量模型未配置')
  if (!s.qdrantReachable) reasons.push('向量库连不上')
  return reasons.length ? `原因：${reasons.join('、')}` : '请检查服务配置后刷新'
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
    statusError.value = e.message || '状态拉取失败'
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
    docsError.value = e.message || '文档列表拉取失败'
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
    await alertDialog('删除失败: ' + (e.message || '未知错误'), { title: '删除失败', tone: 'danger' })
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
    await Promise.all([loadStatus(), loadDocs()])
  } catch (e) {
    ingestFailed.value = true
    ingestMsg.value = e.message || '保存失败'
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
.knowledge-page { gap: 18px; }
.status-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 16px 18px;
}
.status-bar.tone-ok {
  border-color: rgba(31, 168, 154, 0.35);
  background: linear-gradient(90deg, rgba(31, 168, 154, 0.08), #fff 40%);
}
.status-bar.tone-warn {
  border-color: rgba(217, 146, 47, 0.4);
  background: linear-gradient(90deg, rgba(217, 146, 47, 0.1), #fff 40%);
}
.status-main { display: flex; align-items: flex-start; gap: 12px; min-width: 0; }
.status-dot {
  width: 10px; height: 10px; border-radius: 50%; margin-top: 6px; flex-shrink: 0;
  background: #94a3b8; box-shadow: 0 0 0 3px rgba(148, 163, 184, 0.2);
}
.tone-ok .status-dot { background: var(--accent); box-shadow: 0 0 0 3px var(--accent-soft); }
.tone-warn .status-dot { background: var(--accent-amber); box-shadow: 0 0 0 3px var(--accent-amber-soft); }
.status-title { margin: 0; font-size: 0.95rem; font-weight: 600; color: var(--text-primary); }
.status-desc { margin: 4px 0 0; font-size: 0.82rem; color: var(--text-tertiary); line-height: 1.4; }

.sync-toggle {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 0.86rem;
  font-weight: 500;
  color: var(--text-secondary);
  cursor: pointer;
  user-select: none;
  margin-right: 4px;
}
.sync-toggle input { width: 15px; height: 15px; accent-color: var(--primary); }
.sync-row {
  flex-direction: row;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.sync-hint { font-size: 0.78rem; color: var(--text-tertiary); font-weight: 400; }

.source-tag {
  font-size: 0.8rem;
  color: var(--text-secondary);
}

.hint-text { font-size: 13px; color: var(--text-secondary); margin: 0; }
.hint-text.error, .error-text { color: #C03535; margin: 0; }

.modal-tip {
  margin: 0 0 18px; padding: 12px 14px; border-radius: 10px;
  background: var(--primary-ghost); color: var(--primary-dark);
  font-size: 0.86rem; line-height: 1.5;
}
.form-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
.form-group { display: flex; flex-direction: column; gap: 6px; }
.form-group.full { grid-column: 1 / -1; }
.form-group label { font-size: 0.82rem; font-weight: 600; color: var(--text-secondary); }
.required { color: #EF4444; }
.form-input.textarea { resize: vertical; min-height: 64px; }
.form-input:disabled {
  background: var(--bg-muted, #f1f5f9);
  color: var(--text-secondary);
  cursor: not-allowed;
}

@media (max-width: 720px) {
  .status-bar { flex-direction: column; align-items: stretch; }
  .form-grid { grid-template-columns: 1fr; }
}
</style>
