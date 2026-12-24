<template>
  <div class="page-shell drugs-page">
    <!-- 顶部 4 列临床指标卡 -->
    <section class="drugs-metrics" aria-label="药品库概览">
      <article v-for="s in summary" :key="s.key" class="metric-card">
        <div class="metric-card__top">
          <span class="metric-dot" :class="`metric-dot--${s.tone}`" aria-hidden="true"></span>
          <span class="metric-card__label">{{ s.label }}</span>
        </div>
        <div class="metric-card__bottom">
          <span class="metric-card__value">{{ s.value }}</span>
          <span v-if="s.sub" class="metric-card__sub">{{ s.sub }}</span>
        </div>
      </article>
    </section>

    <!-- 批量导入 / Excel 导入结果横幅 -->
    <transition name="fade-banner">
      <div v-if="batchHint" class="result-banner" role="status">
        <span class="result-banner__icon" aria-hidden="true">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <circle cx="10" cy="10" r="7.5" />
            <path d="M10 9v4M10 6.5h.01" />
          </svg>
        </span>
        <span class="result-banner__text">{{ batchHint }}</span>
        <button type="button" class="result-banner__close" aria-label="关闭提示" @click="batchHint = ''">×</button>
      </div>
    </transition>

    <!-- 勾选未进库药品时展示的批量操作条 -->
    <transition name="fade-banner">
      <div v-if="selectedIds.length" class="batch-bar">
        <div class="batch-bar__left">
          <span class="batch-bar__count">已选择 {{ selectedIds.length }} 条未进库药品</span>
          <button type="button" class="batch-bar__clear" @click="selectedIds = []">取消选择</button>
        </div>
        <button type="button" class="btn btn-primary btn-sm" :disabled="batching" @click="batchIngest">
          {{ batching ? '写入知识库中…' : `批量写入知识库（${selectedIds.length}）` }}
        </button>
      </div>
    </transition>

    <DataTable
      title="药品信息库"
      subtitle="维护标准药品说明书与批准文号；支持 Excel 批量导入及一键写入依尼知识库"
      :columns="columns"
      :data="paginatedDrugs"
      :show-pagination="true"
      :current-page="currentPage"
      :page-size="pageSize"
      :total="filteredDrugs.length"
      @page-change="currentPage = $event"
    >
      <template #actions>
        <button type="button" class="btn btn-secondary" :disabled="importing" @click="downloadTemplate">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" width="15" height="15" aria-hidden="true">
            <path d="M10 3v9m0 0l-3.5-3.5M10 12l3.5-3.5M4 15.5h12" />
          </svg>
          下载模板
        </button>
        <button type="button" class="btn btn-secondary" :disabled="importing" @click="triggerImport">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" width="15" height="15" aria-hidden="true">
            <path d="M10 12V3m0 0L6.5 6.5M10 3l3.5 3.5M4 15.5h12" />
          </svg>
          {{ importing ? '导入中…' : 'Excel 导入' }}
        </button>
        <input
          ref="fileInput"
          type="file"
          accept=".xlsx,.xls,.csv"
          class="hidden-file"
          @change="onImportFile"
        />
        <button type="button" class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" width="15" height="15" aria-hidden="true">
            <path d="M10 4v12M4 10h12" />
          </svg>
          添加药品
        </button>
      </template>

      <template #filters>
        <div class="filters-bar">
          <div class="filters-left">
            <label v-if="selectableRows.length" class="select-all">
              <input type="checkbox" :checked="allSelectableChecked" @change="toggleSelectAll" />
              <span>全选未进库（{{ selectableRows.length }}）</span>
            </label>

            <div class="search-box">
              <svg class="search-box__icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <circle cx="9" cy="9" r="5.5" />
                <path d="M13.5 13.5L17 17" />
              </svg>
              <input
                v-model="searchQuery"
                type="text"
                placeholder="搜索商品名 / 通用名 / 批准文号…"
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

            <!-- 美化后的自定义分类下拉框 -->
            <div ref="categoryDropdownRef" class="custom-select" :class="{ open: categoryOpen }">
              <button
                type="button"
                class="custom-select__trigger"
                :aria-expanded="categoryOpen"
                aria-haspopup="listbox"
                @click="categoryOpen = !categoryOpen"
                @keydown.escape="categoryOpen = false"
              >
                <span class="custom-select__value" :class="{ placeholder: !categoryFilter }">
                  {{ categoryFilter || '全部分类' }}
                </span>
                <svg class="custom-select__arrow" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                  <path d="M6 8l4 4 4-4" />
                </svg>
              </button>
              <transition name="dropdown">
                <ul v-if="categoryOpen" class="custom-select__menu" role="listbox">
                  <li
                    role="option"
                    :aria-selected="categoryFilter === ''"
                    class="custom-select__option"
                    :class="{ active: categoryFilter === '' }"
                    @click="selectCategory('')"
                  >
                    <span>全部分类</span>
                    <svg v-if="categoryFilter === ''" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" width="14" height="14" aria-hidden="true">
                      <path d="M4.5 10.5l3.5 3.5 7.5-8" />
                    </svg>
                  </li>
                  <li
                    v-for="c in categoryOptions"
                    :key="c"
                    role="option"
                    :aria-selected="categoryFilter === c"
                    class="custom-select__option"
                    :class="{ active: categoryFilter === c }"
                    @click="selectCategory(c)"
                  >
                    <span>{{ c }}</span>
                    <svg v-if="categoryFilter === c" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" width="14" height="14" aria-hidden="true">
                      <path d="M4.5 10.5l3.5 3.5 7.5-8" />
                    </svg>
                  </li>
                </ul>
              </transition>
            </div>
          </div>

          <!-- 知识库状态分段切换（带平滑滑块） -->
          <div ref="segmentedRef" class="segmented" role="group" aria-label="按知识库状态筛选">
            <div
              v-show="segThumb.visible"
              class="segmented__thumb"
              :class="{ ready: segThumb.ready }"
              :style="{
                transform: `translateX(${segThumb.left}px)`,
                width: `${segThumb.width}px`
              }"
              aria-hidden="true"
            ></div>
            <button
              type="button"
              class="segmented__btn"
              :class="{ active: statusFilter === '' }"
              @click="statusFilter = ''"
            >
              全部
            </button>
            <button
              type="button"
              class="segmented__btn"
              :class="{ active: statusFilter === 'in_kb' }"
              @click="statusFilter = 'in_kb'"
            >
              已进知识库
            </button>
            <button
              type="button"
              class="segmented__btn"
              :class="{ active: statusFilter === 'not_in_kb' }"
              @click="statusFilter = 'not_in_kb'"
            >
              未进知识库
            </button>
          </div>
        </div>
      </template>

      <template #cell-select="{ row }">
        <input
          type="checkbox"
          class="row-check"
          :checked="selectedIds.includes(row.id)"
          :disabled="row.status === 'in_kb'"
          :title="row.status === 'in_kb' ? '已在知识库' : '选择写入知识库'"
          @change="toggleSelect(row)"
        />
      </template>

      <template #cell-tradeName="{ row }">
        <div class="drug-cell">
          <img v-if="row.imageUrl" :src="row.imageUrl" class="drug-img" alt="" />
          <div v-else class="drug-avatar">{{ (row.tradeName || row.genericName || '?')[0] }}</div>
          <div class="drug-info">
            <span class="drug-name">{{ row.tradeName || '-' }}</span>
            <span v-if="row.genericName" class="drug-generic">{{ row.genericName }}</span>
          </div>
        </div>
      </template>

      <template #cell-category="{ value }">
        <span class="category-tag">{{ value || '未分类' }}</span>
      </template>

      <template #cell-approvalNumber="{ value }">
        <code class="approval-code">{{ value || '-' }}</code>
      </template>

      <template #cell-isNationalDrug="{ value }">
        <span class="pill-badge" :class="value ? 'pill-badge--blue' : 'pill-badge--neutral'">
          <span class="pill-dot" aria-hidden="true"></span>
          {{ value ? '国药' : '非国药' }}
        </span>
      </template>

      <template #cell-status="{ value }">
        <span class="pill-badge" :class="value === 'in_kb' ? 'pill-badge--mint' : 'pill-badge--amber'">
          <span class="pill-dot" aria-hidden="true"></span>
          {{ value === 'in_kb' ? '已进知识库' : '未进知识库' }}
        </span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button type="button" class="icon-btn" title="编辑药品" @click="openEdit(row)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M13.5 3.5l3 3L7 16H4v-3l9.5-9.5z" />
            </svg>
          </button>
          <button type="button" class="icon-btn danger" title="删除药品" @click="deleteDrug(row)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M4.5 6h11M8 6V4.5A1.5 1.5 0 019.5 3h1A1.5 1.5 0 0112 4.5V6m-6 0l.7 9.5A1.5 1.5 0 008.2 17h3.6a1.5 1.5 0 001.5-1.5L14 6" />
            </svg>
          </button>
        </div>
      </template>
    </DataTable>

    <!-- 新增 / 编辑药品弹窗 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="showModal = false">
          <div class="modal modal-lg drug-modal">
            <div class="modal-header">
              <div>
                <h3>{{ editingDrug ? '编辑药品资料' : '添加新药品' }}</h3>
                <p class="modal-sub">填写批准文号后将自动识别药品分类与国药属性</p>
              </div>
              <button type="button" class="modal-close" aria-label="关闭弹窗" @click="showModal = false">×</button>
            </div>

            <div class="modal-body">
              <div v-if="editingDrug" class="kb-tip">
                <span class="pill-badge" :class="editingDrug.status === 'in_kb' ? 'pill-badge--mint' : 'pill-badge--amber'">
                  <span class="pill-dot" aria-hidden="true"></span>
                  {{ editingDrug.status === 'in_kb' ? '已进知识库' : '未进知识库' }}
                </span>
                <span>知识库状态由「依尼知识库」录入时自动同步，此处不可手动修改。</span>
              </div>

              <!-- 分区 1：基础信息 -->
              <section class="form-section">
                <h4 class="form-section__title">基础信息</h4>
                <div class="form-grid">
                  <div class="form-group full">
                    <label>药品图片</label>
                    <div class="image-upload-row">
                      <div v-if="form.imageUrl" class="image-preview">
                        <img :src="form.imageUrl" alt="药品图片" />
                        <button type="button" class="image-remove" title="移除图片" @click="form.imageUrl = ''">×</button>
                      </div>
                      <div v-else class="image-placeholder">
                        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" width="22" height="22" aria-hidden="true">
                          <rect x="3" y="4" width="18" height="16" rx="3" />
                          <circle cx="9" cy="10" r="1.5" />
                          <path d="M4 17l5-4.5 3.5 3 3-2.5L20 17" />
                        </svg>
                        <span>未上传</span>
                      </div>
                      <div class="image-upload-actions">
                        <button type="button" class="btn btn-secondary btn-sm" :disabled="uploadingImage" @click="imageInput?.click()">
                          {{ uploadingImage ? '上传中…' : form.imageUrl ? '更换图片' : '上传图片' }}
                        </button>
                        <p class="image-tip">支持 jpg / png / webp，文件不超过 5MB</p>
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
                    <input v-model="form.manufacturer" type="text" placeholder="输入生产企业名称" class="form-input" />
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

              <!-- 分区 2：用法用量 -->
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
                </div>
              </section>

              <!-- 分区 3：安全警示 -->
              <section class="form-section">
                <h4 class="form-section__title">安全警示</h4>
                <div class="form-grid">
                  <div class="form-group full">
                    <label>注意事项</label>
                    <textarea v-model="form.warnings" rows="2" class="form-input textarea" placeholder="不良反应、特殊人群提示等" />
                  </div>
                  <div class="form-group full">
                    <label>禁忌</label>
                    <textarea v-model="form.contraindications" rows="2" class="form-input textarea" placeholder="禁用人群或合并用药禁忌" />
                  </div>
                </div>
              </section>
            </div>

            <div class="modal-footer">
              <button type="button" class="btn btn-ghost" @click="showModal = false">取消</button>
              <button type="button" class="btn btn-primary" @click="saveDrug">保存药品</button>
            </div>
          </div>
        </div>
      </transition>
    </Teleport>
  </div>
</template>

<script setup>
import { ref, reactive, computed, watch, nextTick, onMounted, onUnmounted } from 'vue'
import DataTable from '../components/DataTable.vue'
import SuggestedSlotsPicker from '../components/SuggestedSlotsPicker.vue'
import { get, post, del, upload, download } from '@/utils/request'
import { confirmDialog, alertDialog, toast } from '@/utils/dialog'
import { ERROR_MESSAGES, toErrorMessage } from '@/utils/errorMessage'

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
const categoryOpen = ref(false)
const categoryDropdownRef = ref(null)
const statusFilter = ref('')
const currentPage = ref(1)
const pageSize = 10
const segmentedRef = ref(null)
const segThumb = reactive({ left: 0, width: 0, visible: false, ready: false })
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

const summary = computed(() => {
  const total = drugs.value.length
  const inKb = drugs.value.filter(d => d.status === 'in_kb').length
  const notInKb = total - inKb
  const national = drugs.value.filter(d => d.isNationalDrug).length
  const kbRate = total ? `${Math.round((inKb / total) * 100)}%` : '0%'
  return [
    { key: 'total', label: '药品总数', value: total, sub: '库内记录', tone: 'blue' },
    { key: 'in_kb', label: '已进知识库', value: inKb, sub: `入库率 ${kbRate}`, tone: 'mint' },
    { key: 'not_in_kb', label: '待进知识库', value: notInKb, sub: notInKb ? '可批量写入' : '已全部入库', tone: 'amber' },
    { key: 'national', label: '国药准字', value: national, sub: '国家标准文号', tone: 'navy' }
  ]
})

const columns = [
  { key: 'select', label: '', width: '44px' },
  { key: 'tradeName', label: '药品名称', width: '240px' },
  { key: 'category', label: '分类', width: '120px' },
  { key: 'approvalNumber', label: '批准文号', width: '190px' },
  { key: 'isNationalDrug', label: '国药属性', width: '100px' },
  { key: 'status', label: '知识库状态', width: '126px' },
  { key: 'actions', label: '操作', width: '96px' }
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

const paginatedDrugs = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredDrugs.value.slice(start, start + pageSize)
})

const selectableRows = computed(() =>
  filteredDrugs.value.filter(d => d.status !== 'in_kb')
)

function selectCategory(val) {
  categoryFilter.value = val
  categoryOpen.value = false
}

async function syncSegThumb() {
  await nextTick()
  const wrap = segmentedRef.value
  if (!wrap) return
  const activeBtn = wrap.querySelector('.segmented__btn.active')
  if (!activeBtn) {
    segThumb.visible = false
    return
  }
  segThumb.left = activeBtn.offsetLeft
  segThumb.width = activeBtn.offsetWidth
  segThumb.visible = true
  if (!segThumb.ready) {
    requestAnimationFrame(() => {
      segThumb.ready = true
    })
  }
}

watch([searchQuery, categoryFilter, statusFilter], () => {
  currentPage.value = 1
})

watch(statusFilter, () => {
  syncSegThumb()
})

function onDocClick(e) {
  if (categoryDropdownRef.value && !categoryDropdownRef.value.contains(e.target)) {
    categoryOpen.value = false
  }
}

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
    const alive = new Set(drugs.value.map(d => d.id))
    selectedIds.value = selectedIds.value.filter(id => alive.has(id))
  } catch (e) {
    console.error('加载药品库失败:', e)
    toast(toErrorMessage(e, ERROR_MESSAGES.LOAD_FAILED), { tone: 'danger' })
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
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.SAVE_FAILED), { title: '保存失败', tone: 'danger' })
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
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.DELETE_FAILED), { title: '删除失败', tone: 'danger' })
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
    await alertDialog(toErrorMessage(err, ERROR_MESSAGES.IMAGE_UPLOAD_FAILED), { title: '上传失败', tone: 'danger' })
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
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.TEMPLATE_DOWNLOAD_FAILED), { title: '下载失败', tone: 'danger' })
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
    await alertDialog(toErrorMessage(err, ERROR_MESSAGES.IMPORT_FAILED), { title: '导入失败', tone: 'danger' })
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
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.BATCH_IMPORT_FAILED), { title: '导入失败', tone: 'danger' })
  } finally {
    batching.value = false
  }
}

onMounted(() => {
  loadDrugs()
  syncSegThumb()
  document.addEventListener('click', onDocClick)
})

onUnmounted(() => {
  document.removeEventListener('click', onDocClick)
})
</script>

<style scoped>
/* ─── 顶部 4 列临床指标卡 ─── */
.drugs-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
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
.metric-dot--amber { background: var(--accent-amber); }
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

/* ─── 结果横幅 & 批量操作条 ─── */
.result-banner,
.batch-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 11px 16px;
  border-radius: var(--radius-md);
  font-size: 0.85rem;
}

.result-banner {
  border: 1px solid rgba(20, 130, 245, 0.2);
  background: var(--primary-ghost);
  color: var(--brand-navy);
}

.result-banner__icon {
  width: 18px;
  height: 18px;
  color: var(--primary);
  flex-shrink: 0;
  display: grid;
  place-items: center;
}

.result-banner__text {
  flex: 1;
  line-height: 1.45;
}

.result-banner__close {
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  font-size: 1.15rem;
  line-height: 1;
  padding: 2px 6px;
  border-radius: 6px;
}

.result-banner__close:hover {
  background: rgba(11, 36, 71, 0.06);
  color: var(--brand-navy);
}

.batch-bar {
  border: 1px solid rgba(20, 130, 245, 0.24);
  background: #ebf4ff;
}

.batch-bar__left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.batch-bar__count {
  font-weight: 600;
  color: var(--primary-dark);
}

.batch-bar__clear {
  border: none;
  background: transparent;
  color: var(--text-secondary);
  font-size: 0.82rem;
  text-decoration: underline;
  text-underline-offset: 2px;
}

.batch-bar__clear:hover {
  color: var(--brand-navy);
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

.filters-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.select-all {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 36px;
  padding: 0 12px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  background: var(--bg-root);
  font-size: 0.82rem;
  font-weight: 500;
  color: var(--text-secondary);
  cursor: pointer;
  white-space: nowrap;
}

.select-all input {
  width: 15px;
  height: 15px;
  accent-color: var(--primary);
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
  width: 330px;
  min-width: 300px;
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

/* 自定义分类下拉框 */
.custom-select {
  position: relative;
  min-width: 138px;
}

.custom-select__trigger {
  width: 100%;
  height: 36px;
  padding: 0 10px 0 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  background: #ffffff;
  color: var(--brand-navy);
  font-size: 0.85rem;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  transition: border-color var(--duration-fast), box-shadow var(--duration-fast), background var(--duration-fast);
}

.custom-select__trigger:hover {
  border-color: #b7cce2;
}

.custom-select.open .custom-select__trigger,
.custom-select__trigger:focus-visible {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-glow);
  outline: none;
}

.custom-select__value.placeholder {
  color: var(--text-secondary);
  font-weight: 400;
}

.custom-select__arrow {
  width: 15px;
  height: 15px;
  color: var(--text-tertiary);
  flex-shrink: 0;
  transition: transform var(--duration-fast) var(--ease-out);
}

.custom-select.open .custom-select__arrow {
  transform: rotate(180deg);
  color: var(--primary);
}

.custom-select__menu {
  position: absolute;
  top: calc(100% + 6px);
  left: 0;
  min-width: 100%;
  width: 164px;
  padding: 5px;
  margin: 0;
  list-style: none;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: #ffffff;
  box-shadow: var(--shadow-lg);
  z-index: 60;
}

.custom-select__option {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 7px 10px;
  border-radius: 6px;
  font-size: 0.84rem;
  color: var(--text-secondary);
  cursor: pointer;
  transition: background var(--duration-fast), color var(--duration-fast);
}

.custom-select__option:hover {
  background: var(--bg-muted);
  color: var(--brand-navy);
}

.custom-select__option.active {
  background: var(--primary-ghost);
  color: var(--primary-dark);
  font-weight: 600;
}

.dropdown-enter-active { transition: all 0.16s var(--ease-out); }
.dropdown-leave-active { transition: all 0.12s var(--ease-out); }
.dropdown-enter-from { opacity: 0; transform: translateY(-4px); }
.dropdown-leave-to { opacity: 0; transform: translateY(-2px); }

/* 知识库状态分段切换（带平滑滑块） */
.segmented {
  position: relative;
  display: inline-flex;
  padding: 3px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  background: var(--bg-root);
}

.segmented__thumb {
  position: absolute;
  top: 3px;
  bottom: 3px;
  left: 0;
  border-radius: 6px;
  background: #ffffff;
  box-shadow: var(--shadow-sm);
  pointer-events: none;
  z-index: 0;
  will-change: transform, width;
}

.segmented__thumb.ready {
  transition:
    transform 240ms cubic-bezier(0.22, 1, 0.36, 1),
    width 240ms cubic-bezier(0.22, 1, 0.36, 1);
}

.segmented__btn {
  position: relative;
  z-index: 1;
  height: 30px;
  padding: 0 12px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--text-secondary);
  font-size: 0.8rem;
  font-weight: 500;
  white-space: nowrap;
  transition: color var(--duration-fast);
}

.segmented__btn:hover {
  color: var(--brand-navy);
}

.segmented__btn.active {
  color: var(--primary-dark);
  font-weight: 600;
}

@media (prefers-reduced-motion: reduce) {
  .segmented__thumb.ready {
    transition: none;
  }
}

/* ─── 表格单元格 ─── */
.drug-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.drug-avatar,
.drug-img {
  width: 38px;
  height: 38px;
  border-radius: 9px;
  flex-shrink: 0;
  border: 1px solid var(--border-light);
}

.drug-avatar {
  display: grid;
  place-items: center;
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  font-size: 0.92rem;
  color: var(--primary-dark);
  background: var(--primary-ghost);
}

.drug-img {
  object-fit: cover;
  background: #ffffff;
}

.drug-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.drug-name {
  font-weight: 600;
  color: var(--brand-navy);
  line-height: 1.3;
}

.drug-generic {
  font-size: 0.76rem;
  color: var(--text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 190px;
}

.category-tag {
  display: inline-block;
  padding: 2px 9px;
  border-radius: 6px;
  background: var(--bg-muted);
  color: var(--text-secondary);
  font-size: 0.78rem;
  font-weight: 500;
}

.approval-code {
  display: inline-block;
  padding: 2px 8px;
  border: 1px solid var(--border-light);
  border-radius: 6px;
  background: var(--bg-root);
  color: var(--brand-navy);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.78rem;
  letter-spacing: 0.01em;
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

.pill-badge--amber {
  background: var(--accent-amber-soft);
  color: #a36214;
}

.pill-badge--neutral {
  background: var(--bg-muted);
  color: var(--text-secondary);
}

/* ─── 弹窗分区与图片上传 ─── */
.modal-sub {
  margin: 3px 0 0;
  font-size: 0.78rem;
  color: var(--text-tertiary);
  font-weight: 400;
}

.kb-tip {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0 0 18px;
  padding: 10px 14px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: var(--bg-root);
  color: var(--text-secondary);
  font-size: 0.82rem;
  line-height: 1.45;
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
  letter-spacing: 0.02em;
}

.image-upload-row {
  display: flex;
  align-items: center;
  gap: 14px;
}

.image-preview {
  position: relative;
  width: 88px;
  height: 88px;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--border);
  background: #ffffff;
}

.image-preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.image-remove {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: 50%;
  background: rgba(11, 36, 71, 0.72);
  color: #ffffff;
  font-size: 14px;
  line-height: 1;
}

.image-placeholder {
  width: 88px;
  height: 88px;
  border-radius: 10px;
  border: 1px dashed var(--border);
  background: var(--bg-root);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  color: var(--text-tertiary);
  font-size: 0.75rem;
}

.image-upload-actions {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
}

.image-tip {
  margin: 0;
  font-size: 0.75rem;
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

.hidden-file {
  display: none;
}

.row-check {
  width: 15px;
  height: 15px;
  accent-color: var(--primary);
  cursor: pointer;
}

.row-check:disabled {
  cursor: not-allowed;
  opacity: 0.35;
}

.fade-banner-enter-active { transition: all 0.2s var(--ease-out); }
.fade-banner-leave-active { transition: all 0.14s var(--ease-out); }
.fade-banner-enter-from,
.fade-banner-leave-to { opacity: 0; transform: translateY(-4px); }

@media (max-width: 1100px) {
  .drugs-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .drugs-metrics {
    grid-template-columns: 1fr;
  }
  .search-box {
    width: 100%;
  }
}
</style>
