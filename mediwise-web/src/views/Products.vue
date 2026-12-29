<template>
  <div class="page-shell">
    <!-- 顶部 4 列临床指标卡 -->
    <section class="page-metrics" aria-label="商品概览">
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

    <DataTable
      title="积分商城商品"
      subtitle="维护积分商城在售商品、积分价格、库存与上下架状态"
      :columns="columns"
      :data="paginatedProducts"
      :show-pagination="true"
      :current-page="currentPage"
      :page-size="pageSize"
      :total="filteredProducts.length"
      @page-change="currentPage = $event"
    >
      <template #actions>
        <button type="button" class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" width="15" height="15" aria-hidden="true">
            <path d="M10 4v12M4 10h12" />
          </svg>
          添加商品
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
              placeholder="搜索商品名称 / 商品编号…"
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
            v-model="statusFilter"
            :options="statusOptions"
            aria-label="按上下架状态筛选"
          />
        </div>
      </template>

      <template #cell-productId="{ value }">
        <code class="mono-code">{{ value || '-' }}</code>
      </template>

      <template #cell-name="{ row }">
        <div class="product-cell">
          <img v-if="row.coverUrl" :src="row.coverUrl" class="product-thumb" alt="" />
          <div v-else class="product-avatar">{{ (row.name || '?')[0] }}</div>
          <div class="product-meta">
            <span class="product-name">{{ row.name }}</span>
            <span v-if="row.description" class="product-desc">{{ row.description }}</span>
          </div>
        </div>
      </template>

      <template #cell-pointsPrice="{ row }">
        <span class="points-chip">{{ row.pointsPrice }} 积分</span>
      </template>

      <template #cell-stock="{ value }">
        <span class="stock-num" :class="{ low: (value ?? 0) < 10 }">
          {{ value ?? 0 }}
          <span v-if="(value ?? 0) < 10" class="low-tag">低库存</span>
        </span>
      </template>

      <template #cell-status="{ row }">
        <span class="pill-badge" :class="row.status === 'on' ? 'pill-badge--mint' : 'pill-badge--neutral'">
          <span class="pill-dot" aria-hidden="true"></span>
          {{ row.status === 'on' ? '上架中' : '已下架' }}
        </span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button type="button" class="icon-btn" title="编辑商品" @click="openEdit(row)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M13.5 3.5l3 3L7 16H4v-3l9.5-9.5z" />
            </svg>
          </button>
          <button type="button" class="icon-btn danger" title="删除商品" @click="deleteProduct(row)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M4.5 6h11M8 6V4.5A1.5 1.5 0 019.5 3h1A1.5 1.5 0 0112 4.5V6m-6 0l.7 9.5A1.5 1.5 0 008.2 17h3.6a1.5 1.5 0 001.5-1.5L14 6" />
            </svg>
          </button>
        </div>
      </template>
    </DataTable>

    <!-- 添加 / 编辑商品弹窗 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="showModal = false">
          <div class="modal">
            <div class="modal-header">
              <div>
                <h3>{{ editingProduct ? '编辑商品' : '添加商品' }}</h3>
                <p class="modal-sub">配置积分商城商品基础信息、库存与封面图</p>
              </div>
              <button type="button" class="modal-close" aria-label="关闭弹窗" @click="showModal = false">×</button>
            </div>
            <div class="modal-body">
              <div class="form-grid">
                <div class="form-group full">
                  <label>商品封面</label>
                  <div class="cover-upload-row">
                    <div v-if="form.coverUrl" class="cover-preview">
                      <img :src="form.coverUrl" alt="封面预览" />
                      <button type="button" class="cover-clear" title="移除封面" @click="form.coverUrl = ''">×</button>
                    </div>
                    <div v-else class="cover-placeholder">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" width="22" height="22" aria-hidden="true">
                        <rect x="3" y="4" width="18" height="16" rx="3" />
                        <circle cx="9" cy="10" r="1.5" />
                        <path d="M4 17l5-4.5 3.5 3 3-2.5L20 17" />
                      </svg>
                      <span>未上传</span>
                    </div>
                    <div class="cover-actions">
                      <label class="btn btn-secondary btn-sm cover-btn" :class="{ busy: uploading }">
                        <input type="file" accept="image/*" hidden @change="onCoverSelected" />
                        <span>{{ uploading ? '上传中…' : (form.coverUrl ? '更换图片' : '上传封面') }}</span>
                      </label>
                      <p class="cover-tip">建议 1:1 正方形图片，支持 jpg / png / webp</p>
                    </div>
                  </div>
                </div>

                <div class="form-group full">
                  <label>商品名称 <span class="required">*</span></label>
                  <input v-model="form.name" type="text" placeholder="请输入商品名称" class="form-input" />
                </div>
                <div class="form-group full">
                  <label>商品描述</label>
                  <input v-model="form.description" type="text" placeholder="简短介绍商品规格或适用场景" class="form-input" />
                </div>
                <div class="form-group">
                  <label>积分价</label>
                  <input v-model.number="form.pointsPrice" type="number" min="0" class="form-input" />
                </div>
                <div class="form-group">
                  <label>库存数量</label>
                  <input v-model.number="form.stock" type="number" min="0" class="form-input" />
                </div>
                <div class="form-group full">
                  <label>上架状态</label>
                  <select v-model="form.status" class="form-input">
                    <option value="on">上架（商城可见）</option>
                    <option value="off">下架（暂不展示）</option>
                  </select>
                </div>
              </div>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn btn-ghost" @click="showModal = false">取消</button>
              <button type="button" class="btn btn-primary" :disabled="saving" @click="saveProduct">
                {{ saving ? '保存中…' : '保存商品' }}
              </button>
            </div>
          </div>
        </div>
      </transition>
    </Teleport>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted } from 'vue'
import DataTable from '../components/DataTable.vue'
import SegmentedControl from '../components/SegmentedControl.vue'
import { get, post, del } from '@/utils/request'
import { confirmDialog, alertDialog, toast } from '@/utils/dialog'
import { ERROR_MESSAGES, toErrorMessage } from '@/utils/errorMessage'

const products = ref([])
const searchQuery = ref('')
const statusFilter = ref('')
const currentPage = ref(1)
const pageSize = 10
const showModal = ref(false)
const editingProduct = ref(null)
const uploading = ref(false)
const saving = ref(false)
const form = ref(emptyProductForm())

const statusOptions = [
  { value: '', label: '全部' },
  { value: 'on', label: '上架中' },
  { value: 'off', label: '已下架' }
]

const summary = computed(() => {
  const total = products.value.length
  const onCount = products.value.filter(p => p.status === 'on').length
  const offCount = products.value.filter(p => p.status === 'off').length
  const lowCount = products.value.filter(p => (p.stock ?? 0) < 10).length
  return [
    { key: 'total', label: '商品总数', value: total, sub: '商城全部商品', tone: 'blue' },
    { key: 'on', label: '上架商品', value: onCount, sub: '当前可兑换', tone: 'mint' },
    { key: 'off', label: '已下架', value: offCount, sub: '暂未展示', tone: 'navy' },
    { key: 'low', label: '低库存预警', value: lowCount, sub: '库存小于 10 件', tone: 'amber' }
  ]
})

const columns = [
  { key: 'productId', label: '商品编号', width: '140px' },
  { key: 'name', label: '商品信息' },
  { key: 'pointsPrice', label: '积分价', width: '120px' },
  { key: 'stock', label: '库存', width: '120px' },
  { key: 'status', label: '状态', width: '110px' },
  { key: 'actions', label: '操作', width: '96px' }
]

const filteredProducts = computed(() =>
  products.value.filter(p => {
    const q = searchQuery.value.trim().toLowerCase()
    if (q) {
      const hitName = (p.name || '').toLowerCase().includes(q)
      const hitId = (p.productId || '').toLowerCase().includes(q)
      if (!hitName && !hitId) return false
    }
    if (statusFilter.value && p.status !== statusFilter.value) return false
    return true
  })
)

const paginatedProducts = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredProducts.value.slice(start, start + pageSize)
})

watch([searchQuery, statusFilter], () => {
  currentPage.value = 1
})

function emptyProductForm() {
  return { name: '', description: '', pointsPrice: 0, stock: 0, status: 'on', coverUrl: '' }
}

function openAdd() {
  editingProduct.value = null
  form.value = emptyProductForm()
  showModal.value = true
}

function openEdit(row) {
  editingProduct.value = row
  form.value = {
    name: row.name || '',
    description: row.description || '',
    pointsPrice: row.pointsPrice ?? 0,
    stock: row.stock ?? 0,
    status: row.status || 'on',
    coverUrl: row.coverUrl || ''
  }
  showModal.value = true
}

async function loadProducts() {
  try {
    products.value = await get('/admin/products')
  } catch (e) {
    console.error('加载商品失败:', e)
    toast(toErrorMessage(e, ERROR_MESSAGES.LOAD_FAILED), { tone: 'danger' })
  }
}

async function onCoverSelected(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  uploading.value = true
  try {
    const fd = new FormData()
    fd.append('file', file)
    const data = await post('/admin/products/upload', fd, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
    form.value.coverUrl = data.url
    toast('封面上传成功', { tone: 'success' })
  } catch (err) {
    await alertDialog(toErrorMessage(err, ERROR_MESSAGES.UPLOAD_FAILED), { title: '上传失败', tone: 'danger' })
  } finally {
    uploading.value = false
  }
}

async function saveProduct() {
  if (!form.value.name?.trim()) {
    await alertDialog('请填写商品名称', { title: '请完善信息', tone: 'warn' })
    return
  }
  saving.value = true
  try {
    const body = { ...form.value }
    if (editingProduct.value) {
      body.productId = editingProduct.value.productId
    }
    await post('/admin/products', body)
    showModal.value = false
    toast('保存成功', { tone: 'success' })
    await loadProducts()
  } catch (e) {
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.SAVE_FAILED), { title: '保存失败', tone: 'danger' })
  } finally {
    saving.value = false
  }
}

async function deleteProduct(row) {
  const ok = await confirmDialog(`确定删除「${row.name}」？`, {
    title: '删除商品',
    tone: 'danger',
    confirmText: '删除'
  })
  if (!ok) return
  try {
    await del(`/admin/products/${row.productId}`)
    toast('已删除', { tone: 'success' })
    await loadProducts()
  } catch (e) {
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.DELETE_FAILED), { title: '删除失败', tone: 'danger' })
  }
}

onMounted(loadProducts)
</script>

<style scoped>
.page-metrics {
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
  width: 310px;
  min-width: 260px;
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

.mono-code {
  display: inline-block;
  padding: 2px 8px;
  border: 1px solid var(--border-light);
  border-radius: 6px;
  background: var(--bg-root);
  color: var(--text-heading);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.78rem;
}

.product-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.product-thumb,
.product-avatar {
  width: 40px;
  height: 40px;
  border-radius: 9px;
  flex-shrink: 0;
  border: 1px solid var(--border-light);
}

.product-thumb {
  object-fit: cover;
  background: var(--bg-card);
}

.product-avatar {
  display: grid;
  place-items: center;
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  font-size: 0.92rem;
  color: var(--primary-dark);
  background: var(--primary-ghost);
}

.product-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.product-name {
  font-weight: 600;
  color: var(--text-heading);
}

.product-desc {
  font-size: 0.76rem;
  color: var(--text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 280px;
}

.points-chip {
  display: inline-block;
  padding: 3px 9px;
  border-radius: 6px;
  background: var(--accent-amber-soft);
  color: var(--text-amber);
  font-family: 'Outfit', sans-serif;
  font-size: 0.82rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.stock-num {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  color: var(--text-heading);
  font-variant-numeric: tabular-nums;
}

.stock-num.low {
  color: var(--text-amber);
}

.low-tag {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--accent-amber-soft);
  color: var(--text-amber);
  font-family: 'DM Sans', sans-serif;
  font-size: 0.7rem;
  font-weight: 500;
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
  color: var(--text-mint);
}

.pill-badge--neutral {
  background: var(--bg-muted);
  color: var(--text-secondary);
}

.modal-sub {
  margin: 3px 0 0;
  font-size: 0.78rem;
  color: var(--text-tertiary);
  font-weight: 400;
}

.required {
  color: var(--danger);
}

.cover-upload-row {
  display: flex;
  align-items: center;
  gap: 14px;
}

.cover-preview {
  position: relative;
  width: 88px;
  height: 88px;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--border);
  background: var(--bg-card);
}

.cover-preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cover-clear {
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

.cover-placeholder {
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

.cover-actions {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
}

.cover-btn {
  cursor: pointer;
}

.cover-btn.busy {
  opacity: 0.6;
  pointer-events: none;
}

.cover-tip {
  margin: 0;
  font-size: 0.75rem;
  color: var(--text-tertiary);
}

@media (max-width: 1100px) {
  .page-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .page-metrics {
    grid-template-columns: 1fr;
  }
  .search-box {
    width: 100%;
  }
}
</style>
