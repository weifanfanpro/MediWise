<template>
  <div class="page-shell">
    <div class="metric-strip">
      <div class="metric-item" v-for="s in summary" :key="s.label">
        <span class="metric-value">{{ s.value }}</span>
        <span class="metric-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="商品列表"
      subtitle="积分商城商品上下架与库存"
      :columns="columns"
      :data="filteredProducts"
      :show-pagination="false"
    >
      <template #actions>
        <button class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="currentColor" width="16" height="16"><path d="M10 3a1 1 0 011 1v5h5a1 1 0 110 2h-5v5a1 1 0 11-2 0v-5H4a1 1 0 110-2h5V4a1 1 0 011-1z"/></svg>
          添加商品
        </button>
      </template>

      <template #filters>
        <input v-model="searchQuery" type="text" placeholder="搜索商品名称…" class="filter-input" />
        <select v-model="statusFilter" class="filter-select">
          <option value="">全部状态</option>
          <option value="on">上架</option>
          <option value="off">下架</option>
        </select>
      </template>

      <template #cell-name="{ row }">
        <div class="product-cell">
          <img v-if="row.coverUrl" :src="row.coverUrl" class="product-thumb" alt="" />
          <div v-else class="product-avatar">{{ (row.name || '?')[0] }}</div>
          <span class="product-name">{{ row.name }}</span>
        </div>
      </template>

      <template #cell-pointsPrice="{ row }">
        <span class="points-tag">{{ row.pointsPrice }} 积分</span>
      </template>

      <template #cell-status="{ row }">
        <span class="status-badge" :class="row.status === 'on' ? 'active' : 'inactive'">{{ row.status === 'on' ? '上架' : '下架' }}</span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button class="icon-btn" title="编辑" @click="openEdit(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path d="M13.586 3.586a2 2 0 112.828 2.828l-.793.793-2.828-2.828.793-.793zM11.379 5.793L3 14.172V17h2.828l8.38-8.379-2.83-2.828z"/></svg>
          </button>
          <button class="icon-btn danger" title="删除" @click="deleteProduct(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M9 2a1 1 0 00-.894.553L7.382 4H4a1 1 0 000 2v10a2 2 0 002 2h8a2 2 0 002-2V6a1 1 0 100-2h-3.382l-.724-1.447A1 1 0 0011 2H9z" clip-rule="evenodd"/></svg>
          </button>
        </div>
      </template>
    </DataTable>

    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="showModal = false">
          <div class="modal">
            <div class="modal-header">
              <h3>{{ editingProduct ? '编辑商品' : '添加商品' }}</h3>
              <button class="modal-close" @click="showModal = false">×</button>
            </div>
            <div class="modal-body">
              <div class="form-grid">
                <div class="form-group full">
                  <label>商品名称</label>
                  <input v-model="form.name" type="text" placeholder="请输入商品名称" class="form-input" />
                </div>
                <div class="form-group full">
                  <label>商品描述</label>
                  <input v-model="form.description" type="text" placeholder="请输入商品描述" class="form-input" />
                </div>
                <div class="form-group">
                  <label>积分价</label>
                  <input v-model.number="form.pointsPrice" type="number" min="0" class="form-input" />
                </div>
                <div class="form-group">
                  <label>库存</label>
                  <input v-model.number="form.stock" type="number" min="0" class="form-input" />
                </div>
                <div class="form-group">
                  <label>状态</label>
                  <select v-model="form.status" class="form-input">
                    <option value="on">上架</option>
                    <option value="off">下架</option>
                  </select>
                </div>
                <div class="form-group full">
                  <label>封面图</label>
                  <div class="cover-upload">
                    <div class="cover-preview" v-if="form.coverUrl">
                      <img :src="form.coverUrl" alt="封面预览" />
                      <button type="button" class="cover-clear" @click="form.coverUrl = ''">移除</button>
                    </div>
                    <label class="cover-picker" :class="{ busy: uploading }">
                      <input type="file" accept="image/*" hidden @change="onCoverSelected" />
                      <span>{{ uploading ? '上传中…' : (form.coverUrl ? '重新上传' : '点击上传图片') }}</span>
                    </label>
                  </div>
                </div>
              </div>
            </div>
            <div class="modal-footer">
              <button class="btn btn-ghost" @click="showModal = false">取消</button>
              <button class="btn btn-primary" :disabled="saving" @click="saveProduct">{{ saving ? '保存中…' : '保存' }}</button>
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
import { get, post, del } from '@/utils/request'
import { confirmDialog, alertDialog, toast } from '@/utils/dialog'

const products = ref([])
const searchQuery = ref('')
const statusFilter = ref('')
const showModal = ref(false)
const editingProduct = ref(null)
const uploading = ref(false)
const saving = ref(false)
const form = ref(emptyProductForm())

const summary = computed(() => [
  { label: '商品总数', value: products.value.length },
  { label: '上架商品', value: products.value.filter(p => p.status === 'on').length },
  { label: '下架商品', value: products.value.filter(p => p.status === 'off').length },
  { label: '低库存', value: products.value.filter(p => p.stock < 10).length }
])

const columns = [
  { key: 'productId', label: '编号', width: '120px' },
  { key: 'name', label: '商品名称' },
  { key: 'pointsPrice', label: '积分价', width: '110px' },
  { key: 'stock', label: '库存', width: '80px' },
  { key: 'status', label: '状态', width: '80px' },
  { key: 'actions', label: '操作', width: '100px' }
]

const filteredProducts = computed(() =>
  products.value.filter(p => {
    if (searchQuery.value && !(p.name || '').includes(searchQuery.value)) return false
    if (statusFilter.value && p.status !== statusFilter.value) return false
    return true
  })
)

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
  } catch (err) {
    await alertDialog('上传失败: ' + (err.message || '未知错误'), { title: '上传失败', tone: 'danger' })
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
    await alertDialog('保存失败: ' + (e.message || '未知错误'), { title: '保存失败', tone: 'danger' })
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
    await alertDialog('删除失败: ' + (e.message || '未知错误'), { title: '删除失败', tone: 'danger' })
  }
}

onMounted(loadProducts)
</script>

<style scoped>
.product-cell { display: flex; align-items: center; gap: 10px; }
.product-thumb {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  object-fit: cover;
  flex-shrink: 0;
  background: var(--bg-muted);
  box-shadow: var(--shadow-sm);
}
.product-avatar {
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
.product-name { font-weight: 600; color: var(--text-primary); }
.points-tag {
  display: inline-block;
  padding: 2px 8px;
  background: var(--accent-amber-soft);
  color: #B36F14;
  border-radius: 6px;
  font-size: 0.78rem;
  font-weight: 500;
}

.cover-upload { display: flex; flex-direction: column; gap: 10px; }
.cover-preview {
  position: relative;
  width: 140px;
  height: 140px;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--border-light);
  background: var(--bg-muted);
}
.cover-preview img { width: 100%; height: 100%; object-fit: cover; }
.cover-clear {
  position: absolute;
  right: 6px;
  top: 6px;
  border: none;
  border-radius: 6px;
  background: rgba(12, 27, 42, 0.6);
  color: #fff;
  font-size: 0.75rem;
  padding: 4px 8px;
  cursor: pointer;
}
.cover-picker {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: fit-content;
  min-width: 140px;
  padding: 10px 14px;
  border: 1px dashed var(--border);
  border-radius: 10px;
  color: var(--text-secondary);
  font-size: 0.85rem;
  cursor: pointer;
  background: var(--bg-muted);
}
.cover-picker:hover { border-color: var(--primary); color: var(--primary-dark); }
.cover-picker.busy { opacity: 0.6; pointer-events: none; }
</style>
