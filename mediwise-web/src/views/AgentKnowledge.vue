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
      title="本会话录入"
      subtitle="字段与药品库一致；可选关联药品库条目，入库后自动标记「已进知识库」"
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

      <template #cell-result="{ row }">
        <span class="status-badge" :class="row.ok ? 'active' : 'inactive'">{{ row.ok ? '已保存' : '失败' }}</span>
      </template>
    </DataTable>

    <section class="panel probe-card">
      <header class="probe-head">
        <h2>试问效果</h2>
        <p>模拟用户提问，查看知识库命中内容（不调用大模型回答）</p>
      </header>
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
            <template v-if="h.metadata?.trade_name || h.metadata?.drug_name">
              · {{ h.metadata.trade_name || h.metadata.drug_name }}
            </template>
            <template v-if="h.metadata?.generic_name"> · {{ h.metadata.generic_name }}</template>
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
                填写字段与「药品库」相同。系统会拼成结构化文本写入向量库；若关联了药品库条目，成功后会标记为已进知识库。
              </p>
              <div class="form-grid">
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
                  <label>批准文号</label>
                  <input v-model="form.approvalNumber" type="text" class="form-input" placeholder="国药准字H…" @blur="onApprovalBlur" />
                </div>
                <div class="form-group">
                  <label>生产单位</label>
                  <input v-model="form.manufacturer" type="text" class="form-input" />
                </div>
                <div class="form-group">
                  <label>分类</label>
                  <select v-model="form.category" class="form-input">
                    <option value="">未指定</option>
                    <option v-for="c in categoryOptions" :key="c" :value="c">{{ c }}</option>
                  </select>
                </div>
                <div class="form-group">
                  <label>是否国药</label>
                  <select v-model="form.isNationalDrug" class="form-input">
                    <option :value="true">是</option>
                    <option :value="false">否</option>
                  </select>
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
import { get, post } from '../utils/request'

const categoryOptions = ['化学药品', '中成药', '生物制品', '进口药品', '保健药品', '体外诊断试剂', '药用辅料', '其他']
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

const searchQuery = ref('')
const searchDrug = ref('')
const searching = ref(false)
const searchMsg = ref('')
const hits = ref([])
const recentLogs = ref([])

const columns = [
  { key: 'time', label: '时间', width: '100px' },
  { key: 'drugName', label: '药品' },
  { key: 'chunkCount', label: '分段数', width: '80px' },
  { key: 'linked', label: '关联药品库', width: '110px' },
  { key: 'result', label: '状态', width: '80px' }
]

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
  if (ready.value) return '可按药品库同套字段录入；关联药品库后会同步「已进知识库」标记'
  const reasons = []
  if (!s.agentEnabled) reasons.push('Agent 未开启')
  if (!s.ragEnabled) reasons.push('知识检索未开启')
  if (!s.embeddingConfigured) reasons.push('向量模型未配置')
  if (!s.qdrantReachable) reasons.push('向量库连不上')
  return reasons.length ? `原因：${reasons.join('、')}` : '请检查服务配置后刷新'
})

function onApprovalBlur() {
  const text = form.approvalNumber || ''
  form.isNationalDrug = text.includes('国药准字')
  const m = text.match(/国药准字\s*([A-Za-z])/i)
  if (m) {
    const cat = letterCategory[m[1].toUpperCase()]
    if (cat) form.category = cat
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

async function loadLibraries() {
  try {
    libraryOptions.value = (await get('/admin/medicine-library/list')) || []
  } catch (e) {
    console.error(e)
  }
}

async function saveKnowledge() {
  if (!form.tradeName?.trim() && !form.genericName?.trim()) {
    ingestMsg.value = '请填写商品名称或通用名称'
    ingestFailed.value = true
    return
  }
  ingesting.value = true
  ingestMsg.value = ''
  ingestFailed.value = false
  try {
    const payload = {
      libraryId: form.libraryId || undefined,
      tradeName: form.tradeName?.trim() || undefined,
      genericName: form.genericName?.trim() || undefined,
      approvalNumber: form.approvalNumber?.trim() || undefined,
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
    const now = new Date()
    const time = `${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}`
    const name = res.displayName || form.tradeName || form.genericName
    recentLogs.value = [
      {
        time,
        drugName: name,
        chunkCount: res.chunkCount,
        linked: form.libraryId ? `ID ${form.libraryId}` : '-',
        ok: true
      },
      ...recentLogs.value
    ].slice(0, 50)
    showModal.value = false
    searchMsg.value = `已保存「${name}」，分成 ${res.chunkCount} 段`
      + (res.libraryMarkedInKb ? '，并已标记药品库为「已进知识库」' : '')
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

onMounted(() => {
  loadStatus()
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

.filter-input.grow { flex: 1; min-width: 200px; }
.filter-input.narrow { width: 160px; min-width: 120px; flex: 0 0 auto; }
.hint-text { font-size: 13px; color: var(--text-secondary); margin: 8px 0 0; }
.hint-text.error, .error-text { color: #C03535; margin: 0; }

.probe-card { padding: 18px 20px; }
.probe-head h2 { margin: 0; font-size: 1rem; font-weight: 600; }
.probe-head p { margin: 6px 0 0; font-size: 0.82rem; color: var(--text-tertiary); }
.probe-row { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 14px; align-items: center; }
.hits-list { margin-top: 14px; display: flex; flex-direction: column; gap: 10px; }
.hit {
  border: 1px solid var(--border-light);
  border-radius: 10px;
  padding: 10px 12px;
  background: var(--bg-muted);
}
.hit-meta { font-size: 12px; color: var(--text-tertiary); margin-bottom: 6px; }
.hit-body {
  margin: 0; white-space: pre-wrap; font-size: 13px; line-height: 1.5;
  font-family: inherit; color: var(--text-primary);
}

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

.status-badge {
  display: inline-block; padding: 3px 10px; border-radius: var(--radius-full);
  font-size: 0.78rem; font-weight: 500;
}
.status-badge.active { background: rgba(16,185,129,0.1); color: #059669; }
.status-badge.inactive { background: rgba(148,163,184,0.18); color: #64748b; }

@media (max-width: 720px) {
  .status-bar { flex-direction: column; align-items: stretch; }
  .probe-row { flex-direction: column; align-items: stretch; }
  .filter-input.narrow { width: 100%; }
  .form-grid { grid-template-columns: 1fr; }
}
</style>
