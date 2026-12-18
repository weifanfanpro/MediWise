<template>
  <div class="page-shell">
    <div class="metric-strip">
      <div class="metric-item" v-for="s in summary" :key="s.label">
        <span class="metric-value">{{ s.value }}</span>
        <span class="metric-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="药品列表"
      subtitle="药品信息库维护；可 Excel 导入，多选后批量写入知识库"
      :columns="columns"
      :data="filteredDrugs"
      :show-pagination="false"
    >
      <template #actions>
        <button class="btn btn-secondary" :disabled="importing" @click="downloadTemplate">下载模板</button>
        <button class="btn btn-secondary" :disabled="importing" @click="triggerImport">
          {{ importing ? '导入中…' : 'Excel 导入' }}
        </button>
        <input
          ref="fileInput"
          type="file"
          accept=".xlsx,.xls,.csv"
          class="hidden-file"
          @change="onImportFile"
        />
        <button
          class="btn btn-secondary"
          :disabled="!selectedIds.length || batching"
          @click="batchIngest"
        >
          {{ batching ? '导入知识库中…' : `批量导入知识库${selectedIds.length ? `（${selectedIds.length}）` : ''}` }}
        </button>
        <button class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="currentColor" width="16" height="16"><path d="M10 3a1 1 0 011 1v5h5a1 1 0 110 2h-5v5a1 1 0 11-2 0v-5H4a1 1 0 110-2h5V4a1 1 0 011-1z"/></svg>
          添加药品
        </button>
      </template>

      <template #filters>
        <label class="select-all" v-if="selectableRows.length">
          <input type="checkbox" :checked="allSelectableChecked" @change="toggleSelectAll" />
          全选未进库（{{ selectableRows.length }}）
        </label>
        <input v-model="searchQuery" type="text" placeholder="搜索商品名 / 通用名 / 批准文号…" class="filter-input" />
        <select v-model="categoryFilter" class="filter-select">
          <option value="">全部分类</option>
          <option v-for="c in categoryOptions" :key="c" :value="c">{{ c }}</option>
        </select>
        <select v-model="statusFilter" class="filter-select">
          <option value="">知识库：全部</option>
          <option value="in_kb">已进知识库</option>
          <option value="not_in_kb">未进知识库</option>
        </select>
      </template>

      <template #cell-select="{ row }">
        <input
          type="checkbox"
          class="row-check"
          :checked="selectedIds.includes(row.id)"
          :disabled="row.status === 'in_kb'"
          :title="row.status === 'in_kb' ? '已在知识库' : '选择'"
          @change="toggleSelect(row)"
        />
      </template>

      <template #cell-tradeName="{ row }">
        <div class="drug-cell">
          <img v-if="row.imageUrl" :src="row.imageUrl" class="drug-img" alt="" />
          <div v-else class="drug-avatar">{{ (row.tradeName || row.genericName || '?')[0] }}</div>
          <div class="drug-info">
            <span class="drug-name">{{ row.tradeName || '-' }}</span>
            <span class="drug-category" v-if="row.genericName">通用名：{{ row.genericName }}</span>
          </div>
        </div>
      </template>

      <template #cell-isNationalDrug="{ value }">
        <span class="status-badge" :class="value ? 'active' : 'inactive'">{{ value ? '国药' : '否' }}</span>
      </template>

      <template #cell-status="{ value }">
        <span class="status-badge" :class="value === 'in_kb' ? 'active' : 'inactive'">
          {{ value === 'in_kb' ? '已进知识库' : '未进知识库' }}
        </span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button class="icon-btn" title="编辑" @click="openEdit(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path d="M13.586 3.586a2 2 0 112.828 2.828l-.793.793-2.828-2.828.793-.793zM11.379 5.793L3 14.172V17h2.828l8.38-8.379-2.83-2.828z"/></svg>
          </button>
          <button class="icon-btn danger" title="删除" @click="deleteDrug(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M9 2a1 1 0 00-.894.553L7.382 4H4a1 1 0 000 2v10a2 2 0 002 2h8a2 2 0 002-2V6a1 1 0 100-2h-3.382l-.724-1.447A1 1 0 0011 2H9z" clip-rule="evenodd"/></svg>
          </button>
        </div>
      </template>
    </DataTable>
    <p v-if="batchHint" class="hint-text">{{ batchHint }}</p>

    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="showModal = false">
          <div class="modal modal-lg">
            <div class="modal-header">
              <h3>{{ editingDrug ? '编辑药品' : '添加药品' }}</h3>
              <button class="modal-close" @click="showModal = false">×</button>
            </div>
            <div class="modal-body">
              <p v-if="editingDrug" class="kb-tip">
                知识库状态：{{ editingDrug.status === 'in_kb' ? '已进知识库' : '未进知识库' }}
                （由「依尼知识库」录入时自动更新，此处不可改）
              </p>
              <div class="form-grid">
                <div class="form-group full">
                  <label>药品图片</label>
                  <div class="image-upload-row">
                    <div v-if="form.imageUrl" class="image-preview">
                      <img :src="form.imageUrl" alt="药品图片" />
                      <button class="image-remove" title="移除图片" @click="form.imageUrl = ''">×</button>
                    </div>
                    <div v-else class="image-placeholder">未上传</div>
                    <div class="image-upload-actions">
                      <button class="btn btn-secondary" :disabled="uploadingImage" @click="imageInput?.click()">
                        {{ uploadingImage ? '上传中…' : form.imageUrl ? '更换图片' : '上传图片' }}
                      </button>
                      <p class="image-tip">支持 jpg / png / webp，不超过 5MB</p>
                    </div>
                    <input
                      ref="imageInput"
                      type="file"
                      accept="image/*"
                      class="hidden-file"
                      @change="onImageFile"
                    />
                  </div>
                </div>
                <div class="form-group">
                  <label>药品商品名称 <span class="required">*</span></label>
                  <input v-model="form.tradeName" type="text" placeholder="例如：感康" class="form-input" />
                </div>
                <div class="form-group">
                  <label>药品通用名称</label>
                  <input v-model="form.genericName" type="text" placeholder="例如：复方氨酚烷胺片" class="form-input" />
                </div>
                <div class="form-group">
                  <label>批准文号 <span class="required">*</span></label>
                  <input
                    v-model="form.approvalNumber"
                    type="text"
                    placeholder="例如：国药准字H200xxxxx"
                    class="form-input"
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
                  <input v-model="form.doseText" type="text" placeholder="例如：每次 1 片" class="form-input" />
                </div>
                <div class="form-group">
                  <label>药品总量</label>
                  <input v-model="form.totalAmountText" type="text" placeholder="例如：24 片" class="form-input" />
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
              </div>
            </div>
            <div class="modal-footer">
              <button class="btn btn-ghost" @click="showModal = false">取消</button>
              <button class="btn btn-primary" @click="saveDrug">保存</button>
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
import SuggestedSlotsPicker from '../components/SuggestedSlotsPicker.vue'
import { get, post, del, upload, download } from '@/utils/request'
import { confirmDialog, alertDialog, toast } from '@/utils/dialog'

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

const drugs = ref([])
const searchQuery = ref('')
const categoryFilter = ref('')
const statusFilter = ref('')
const showModal = ref(false)
const editingDrug = ref(null)
const selectedIds = ref([])
const fileInput = ref(null)
const importing = ref(false)
const batching = ref(false)
const batchHint = ref('')
const emptyForm = {
  tradeName: '',
  genericName: '',
  approvalNumber: '',
  manufacturer: '',
  indication: '',
  dosageSummary: '',
  dailyFrequency: 1,
  doseText: '',
  totalAmountText: '',
  usageMethod: 'oral',
  isQuantifiable: false,
  mealTiming: 'none',
  suggestedSlots: '',
  warnings: '',
  contraindications: '',
  category: '',
  isNationalDrug: false,
  imageUrl: ''
}
const form = ref({ ...emptyForm })
const imageInput = ref(null)
const uploadingImage = ref(false)

const summary = computed(() => [
  { label: '药品总数', value: drugs.value.length },
  { label: '已进知识库', value: drugs.value.filter(d => d.status === 'in_kb').length },
  { label: '未进知识库', value: drugs.value.filter(d => d.status !== 'in_kb').length },
  { label: '国药', value: drugs.value.filter(d => d.isNationalDrug).length }
])

const columns = [
  { key: 'select', label: '', width: '44px' },
  { key: 'tradeName', label: '商品名称', width: '200px' },
  { key: 'category', label: '分类', width: '110px' },
  { key: 'approvalNumber', label: '批准文号', width: '160px' },
  { key: 'isNationalDrug', label: '国药', width: '70px' },
  { key: 'status', label: '知识库', width: '110px' },
  { key: 'actions', label: '操作', width: '100px' }
]

const filteredDrugs = computed(() =>
  drugs.value.filter(d => {
    const q = searchQuery.value.trim()
    if (q) {
      const hit = [d.tradeName, d.genericName, d.approvalNumber, d.indication]
        .some(v => (v || '').includes(q))
      if (!hit) return false
    }
    if (categoryFilter.value && d.category !== categoryFilter.value) return false
    if (statusFilter.value === 'in_kb' && d.status !== 'in_kb') return false
    if (statusFilter.value === 'not_in_kb' && d.status === 'in_kb') return false
    return true
  })
)

const selectableRows = computed(() =>
  filteredDrugs.value.filter(d => d.status !== 'in_kb')
)

const allSelectableChecked = computed(() => {
  const ids = selectableRows.value.map(d => d.id)
  return ids.length > 0 && ids.every(id => selectedIds.value.includes(id))
})

function inferFromApproval(approvalNumber) {
  const text = approvalNumber || ''
  const national = text.includes('国药准字')
  const m = text.match(/国药准字\s*([A-Za-z])/i)
  const category = m ? (letterCategory[m[1].toUpperCase()] || '其他') : (text.trim() ? '其他' : '')
  return { national, category }
}

function syncFromApproval() {
  const { national, category } = inferFromApproval(form.value.approvalNumber)
  form.value.isNationalDrug = national
  form.value.category = category
}

function toggleSelect(row) {
  if (row.status === 'in_kb') return
  const id = row.id
  if (selectedIds.value.includes(id)) {
    selectedIds.value = selectedIds.value.filter(x => x !== id)
  } else {
    selectedIds.value = [...selectedIds.value, id]
  }
}

function toggleSelectAll(e) {
  const checked = e.target.checked
  const ids = selectableRows.value.map(d => d.id)
  if (checked) {
    selectedIds.value = [...new Set([...selectedIds.value, ...ids])]
  } else {
    const drop = new Set(ids)
    selectedIds.value = selectedIds.value.filter(id => !drop.has(id))
  }
}

function openAdd() {
  editingDrug.value = null
  form.value = { ...emptyForm }
  showModal.value = true
}

function openEdit(row) {
  editingDrug.value = row
  form.value = {
    ...emptyForm,
    ...row,
    isQuantifiable: !!row.isQuantifiable,
    isNationalDrug: !!row.isNationalDrug
  }
  syncFromApproval()
  showModal.value = true
}

async function loadDrugs() {
  try {
    drugs.value = await get('/admin/medicine-library/list')
    // 清理已不存在的选中项
    const alive = new Set(drugs.value.map(d => d.id))
    selectedIds.value = selectedIds.value.filter(id => alive.has(id))
  } catch (e) {
    console.error('加载药品库失败:', e)
  }
}

async function saveDrug() {
  if (!form.value.tradeName?.trim()) {
    await alertDialog('请输入药品商品名称', { title: '请完善信息', tone: 'warn' })
    return
  }
  if (!form.value.approvalNumber?.trim()) {
    await alertDialog('请输入批准文号', { title: '请完善信息', tone: 'warn' })
    return
  }
  try {
    syncFromApproval()
    const payload = { ...form.value }
    delete payload.status
    await post('/admin/medicine-library', payload)
    showModal.value = false
    toast('保存成功', { tone: 'success' })
    await loadDrugs()
  } catch (e) {
    await alertDialog('保存失败: ' + (e.message || '未知错误'), { title: '保存失败', tone: 'danger' })
  }
}

async function deleteDrug(row) {
  const title = row.tradeName || row.genericName || '该药品'
  const ok = await confirmDialog(`确定删除药品「${title}」？此操作不可恢复。`, {
    title: '删除药品',
    tone: 'danger',
    confirmText: '删除'
  })
  if (!ok) return
  try {
    await del(`/admin/medicine-library/${row.id}`)
    toast('已删除', { tone: 'success' })
    await loadDrugs()
  } catch (e) {
    await alertDialog('删除失败: ' + (e.message || '未知错误'), { title: '删除失败', tone: 'danger' })
  }
}

async function onImageFile(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  if (file.size > 5 * 1024 * 1024) {
    await alertDialog('图片大小不能超过 5MB', { title: '文件过大', tone: 'warn' })
    return
  }
  uploadingImage.value = true
  try {
    const fd = new FormData()
    fd.append('file', file)
    const res = await upload('/admin/medicine-library/upload-image', fd)
    form.value.imageUrl = res.url
    toast('图片上传成功', { tone: 'success' })
  } catch (err) {
    await alertDialog('图片上传失败: ' + (err.message || '未知错误'), { title: '上传失败', tone: 'danger' })
  } finally {
    uploadingImage.value = false
  }
}

function triggerImport() {
  fileInput.value?.click()
}

async function downloadTemplate() {
  try {
    await download('/admin/medicine-library/import-template', 'medicine-library-template.csv')
  } catch (e) {
    await alertDialog('模板下载失败: ' + (e.message || '未知错误'), { title: '下载失败', tone: 'danger' })
  }
}

async function onImportFile(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  importing.value = true
  batchHint.value = ''
  try {
    const fd = new FormData()
    fd.append('file', file)
    const res = await upload('/admin/medicine-library/import', fd)
    const failMsg = (res.errors || []).slice(0, 5).join('；')
    batchHint.value = `Excel 导入完成：成功 ${res.success || 0}，失败 ${res.failed || 0}`
      + (failMsg ? `。${failMsg}` : '')
    toast('Excel 导入完成', { tone: 'success' })
    await loadDrugs()
  } catch (err) {
    await alertDialog('导入失败: ' + (err.message || '未知错误'), { title: '导入失败', tone: 'danger' })
  } finally {
    importing.value = false
  }
}

async function batchIngest() {
  if (!selectedIds.value.length) return
  const ok = await confirmDialog(
    `将选中的 ${selectedIds.value.length} 条药品写入知识库？已在库的会自动跳过。`,
    { title: '批量写入知识库', tone: 'warn', confirmText: '写入知识库' }
  )
  if (!ok) return
  batching.value = true
  batchHint.value = ''
  try {
    const res = await post(
      '/admin/agent/knowledge/ingest/from-library',
      { ids: selectedIds.value },
      { timeout: 300000 }
    )
    const failMsg = (res.errors || []).slice(0, 5).join('；')
    batchHint.value = `批量导入知识库：成功 ${res.success || 0}，跳过 ${res.skipped || 0}，失败 ${res.failed || 0}`
      + (failMsg ? `。${failMsg}` : '')
    selectedIds.value = []
    toast('批量写入已完成', { tone: 'success' })
    await loadDrugs()
  } catch (e) {
    await alertDialog('批量导入失败: ' + (e.message || '未知错误'), { title: '导入失败', tone: 'danger' })
  } finally {
    batching.value = false
  }
}

onMounted(loadDrugs)
</script>

<style scoped>
.drug-cell { display: flex; align-items: center; gap: 10px; }
.drug-avatar {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
  font-size: 0.88rem;
  color: var(--primary-dark);
  background: var(--primary-ghost);
  flex-shrink: 0;
}
.drug-info { display: flex; flex-direction: column; gap: 2px; }
.drug-img {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  object-fit: cover;
  flex-shrink: 0;
}

.image-upload-row { display: flex; align-items: center; gap: 14px; }
.image-preview {
  position: relative;
  width: 96px;
  height: 96px;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--border, #e2e8f0);
}
.image-preview img { width: 100%; height: 100%; object-fit: cover; }
.image-remove {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 20px;
  height: 20px;
  border: none;
  border-radius: 50%;
  background: rgba(15, 23, 42, 0.6);
  color: #fff;
  font-size: 14px;
  line-height: 1;
  cursor: pointer;
}
.image-placeholder {
  width: 96px;
  height: 96px;
  border-radius: 10px;
  border: 1px dashed var(--border, #cbd5e1);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-tertiary);
  font-size: 0.8rem;
}
.image-upload-actions { display: flex; flex-direction: column; gap: 6px; }
.image-tip { margin: 0; font-size: 0.75rem; color: var(--text-tertiary); }
.drug-name { font-weight: 600; color: var(--text-primary); }
.drug-category { font-size: 0.75rem; color: var(--text-tertiary); }

.status-badge {
  display: inline-block;
  padding: 3px 10px;
  border-radius: var(--radius-full);
  font-size: 0.78rem;
  font-weight: 500;
}
.status-badge.active { background: rgba(16,185,129,0.1); color: #059669; }
.status-badge.inactive { background: rgba(148,163,184,0.18); color: #64748b; }

.kb-tip {
  margin: 0 0 14px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  font-size: 0.82rem;
  line-height: 1.45;
}
.form-input.textarea { resize: vertical; min-height: 64px; }
.form-input:disabled {
  background: var(--bg-muted, #f1f5f9);
  color: var(--text-secondary);
  cursor: not-allowed;
}
.required { color: #EF4444; }

.hidden-file { display: none; }
.row-check { width: 15px; height: 15px; accent-color: var(--primary); cursor: pointer; }
.row-check:disabled { cursor: not-allowed; opacity: 0.4; }

.select-all {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 0.82rem;
  color: var(--text-secondary);
  cursor: pointer;
  white-space: nowrap;
  margin-right: 8px;
}
.select-all input { width: 15px; height: 15px; accent-color: var(--primary); }

.hint-text {
  margin: 0;
  font-size: 0.84rem;
  color: var(--text-secondary);
}
</style>
