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
      subtitle="药品信息库维护；「知识库」列表示是否已写入依尼向量库"
      :columns="columns"
      :data="filteredDrugs"
      :show-pagination="false"
    >
      <template #actions>
        <button class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="currentColor" width="16" height="16"><path d="M10 3a1 1 0 011 1v5h5a1 1 0 110 2h-5v5a1 1 0 11-2 0v-5H4a1 1 0 110-2h5V4a1 1 0 011-1z"/></svg>
          添加药品
        </button>
      </template>

      <template #filters>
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

      <template #cell-tradeName="{ row }">
        <div class="drug-cell">
          <div class="drug-avatar">{{ (row.tradeName || row.genericName || '?')[0] }}</div>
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
                <div class="form-group">
                  <label>药品商品名称 <span class="required">*</span></label>
                  <input v-model="form.tradeName" type="text" placeholder="例如：感康" class="form-input" />
                </div>
                <div class="form-group">
                  <label>药品通用名称</label>
                  <input v-model="form.genericName" type="text" placeholder="例如：复方氨酚烷胺片" class="form-input" />
                </div>
                <div class="form-group">
                  <label>批准文号</label>
                  <input
                    v-model="form.approvalNumber"
                    type="text"
                    placeholder="例如：国药准字H200xxxxx"
                    class="form-input"
                    @blur="onApprovalBlur"
                  />
                </div>
                <div class="form-group">
                  <label>生产单位</label>
                  <input v-model="form.manufacturer" type="text" class="form-input" />
                </div>
                <div class="form-group">
                  <label>分类（批准文号字母类别）</label>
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
import { get, post, del } from '@/utils/request'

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
  isNationalDrug: false
}
const form = ref({ ...emptyForm })

const summary = computed(() => [
  { label: '药品总数', value: drugs.value.length },
  { label: '已进知识库', value: drugs.value.filter(d => d.status === 'in_kb').length },
  { label: '未进知识库', value: drugs.value.filter(d => d.status !== 'in_kb').length },
  { label: '国药', value: drugs.value.filter(d => d.isNationalDrug).length }
])

const columns = [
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

function inferFromApproval(approvalNumber) {
  const text = approvalNumber || ''
  const national = text.includes('国药准字')
  const m = text.match(/国药准字\s*([A-Za-z])/i)
  const category = m ? (letterCategory[m[1].toUpperCase()] || '') : ''
  return { national, category }
}

function onApprovalBlur() {
  const { national, category } = inferFromApproval(form.value.approvalNumber)
  form.value.isNationalDrug = national
  if (category) form.value.category = category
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
  showModal.value = true
}

async function loadDrugs() {
  try {
    drugs.value = await get('/admin/medicine-library/list')
  } catch (e) {
    console.error('加载药品库失败:', e)
  }
}

async function saveDrug() {
  if (!form.value.tradeName?.trim()) {
    alert('请输入药品商品名称')
    return
  }
  try {
    const payload = { ...form.value }
    delete payload.status
    await post('/admin/medicine-library', payload)
    showModal.value = false
    await loadDrugs()
  } catch (e) {
    alert('保存失败: ' + (e.message || '未知错误'))
  }
}

async function deleteDrug(row) {
  const title = row.tradeName || row.genericName || '该药品'
  if (!confirm(`确定删除药品「${title}」？此操作不可恢复。`)) return
  try {
    await del(`/admin/medicine-library/${row.id}`)
    await loadDrugs()
  } catch (e) {
    alert('删除失败: ' + (e.message || '未知错误'))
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
</style>
