<template>
  <div class="page-shell">
    <!-- 顶部 4 列临床指标卡 -->
    <section class="page-metrics" aria-label="管理员概览">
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
      title="系统管理员"
      subtitle="管理后台访问账号、角色权限与启用状态（仅超级管理员可增删改）"
      :columns="columns"
      :data="paginatedAdmins"
      :show-pagination="true"
      :current-page="currentPage"
      :page-size="pageSize"
      :total="filteredAdmins.length"
      @page-change="currentPage = $event"
    >
      <template #actions>
        <button v-if="appStore.isSuperAdmin" type="button" class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" width="15" height="15" aria-hidden="true">
            <path d="M10 4v12M4 10h12" />
          </svg>
          添加管理员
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
              placeholder="搜索管理员用户名 / 角色…"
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
            aria-label="按账号状态筛选"
          />
        </div>
      </template>

      <template #cell-username="{ row }">
        <div class="admin-cell">
          <div class="admin-avatar">{{ (row.username || '?')[0].toUpperCase() }}</div>
          <div class="admin-meta">
            <span class="admin-name">{{ row.username }}</span>
            <span v-if="row.username === 'admin'" class="builtin-tag">系统内置</span>
          </div>
        </div>
      </template>

      <template #cell-role="{ value }">
        <span class="role-badge" :class="roleClass(value)">{{ roleLabel(value) }}</span>
      </template>

      <template #cell-lastLoginAt="{ value }">
        <span class="mono-text">{{ formatTime(value) }}</span>
      </template>

      <template #cell-status="{ value }">
        <span class="pill-badge" :class="value === 'enabled' ? 'pill-badge--mint' : 'pill-badge--neutral'">
          <span class="pill-dot" aria-hidden="true"></span>
          {{ value === 'enabled' ? '正常' : '已禁用' }}
        </span>
      </template>

      <template #cell-actions="{ row }">
        <div v-if="appStore.isSuperAdmin && row.username !== 'admin'" class="action-btns">
          <button
            type="button"
            class="icon-btn"
            :title="row.status === 'enabled' ? '禁用账号' : '启用账号'"
            @click="toggleStatus(row)"
          >
            <svg v-if="row.status === 'enabled'" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <circle cx="10" cy="10" r="7" />
              <path d="M5.5 5.5l9 9" />
            </svg>
            <svg v-else viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <circle cx="10" cy="10" r="7" />
              <path d="M7.2 10.2l2 2 3.8-4.2" />
            </svg>
          </button>
          <button type="button" class="icon-btn danger" title="删除管理员" @click="deleteAdmin(row)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M4.5 6h11M8 6V4.5A1.5 1.5 0 019.5 3h1A1.5 1.5 0 0112 4.5V6m-6 0l.7 9.5A1.5 1.5 0 008.2 17h3.6a1.5 1.5 0 001.5-1.5L14 6" />
            </svg>
          </button>
        </div>
        <span v-else class="protected-text">{{ row.username === 'admin' ? '受保护' : '-' }}</span>
      </template>
    </DataTable>

    <!-- 添加管理员弹窗 -->
    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="showModal = false">
          <div class="modal">
            <div class="modal-header">
              <div>
                <h3>添加管理员</h3>
                <p class="modal-sub">创建新的后台管理员账号并分配对应业务角色</p>
              </div>
              <button type="button" class="modal-close" aria-label="关闭弹窗" @click="showModal = false">×</button>
            </div>
            <div class="modal-body">
              <div class="form-grid">
                <div class="form-group">
                  <label>用户名 <span class="required">*</span></label>
                  <input v-model="form.username" type="text" placeholder="请输入登录用户名" class="form-input" />
                </div>
                <div class="form-group">
                  <label>初始密码 <span class="required">*</span></label>
                  <input v-model="form.password" type="password" placeholder="至少 6 位字符" class="form-input" />
                </div>
                <div class="form-group full">
                  <label>分配角色</label>
                  <select v-model="form.role" class="form-input">
                    <option value="operator">运营管理员</option>
                    <option value="cs">客服管理员</option>
                    <option value="tech">技术管理员</option>
                    <option value="finance">财务管理员</option>
                  </select>
                </div>
                <p v-if="formError" class="form-error">{{ formError }}</p>
              </div>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn btn-ghost" :disabled="saving" @click="showModal = false">取消</button>
              <button type="button" class="btn btn-primary" :disabled="saving" @click="saveAdmin">
                {{ saving ? '保存中…' : '确认创建' }}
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
import { useAppStore } from '@/stores/app'
import { get, post, del } from '@/utils/request'
import { confirmDialog, alertDialog, toast } from '@/utils/dialog'
import { ERROR_MESSAGES, toErrorMessage } from '@/utils/errorMessage'

const appStore = useAppStore()
const admins = ref([])
const searchQuery = ref('')
const statusFilter = ref('')
const currentPage = ref(1)
const pageSize = 10
const showModal = ref(false)
const saving = ref(false)
const formError = ref('')
// 角色值与后端 AppConstants 一致（super_admin / operator / cs / tech / finance）
const form = ref({ username: '', password: '', role: 'operator' })

const statusOptions = [
  { value: '', label: '全部' },
  { value: 'enabled', label: '正常' },
  { value: 'disabled', label: '已禁用' }
]

const summary = computed(() => {
  const total = admins.value.length
  const enabled = admins.value.filter(a => a.status === 'enabled').length
  const disabled = admins.value.filter(a => a.status === 'disabled').length
  const roleCount = new Set(admins.value.map(a => a.role)).size
  return [
    { key: 'total', label: '管理员总数', value: total, sub: '后台全部账号', tone: 'blue' },
    { key: 'enabled', label: '正常状态', value: enabled, sub: '允许登录工作台', tone: 'mint' },
    { key: 'disabled', label: '已禁用', value: disabled, sub: '已暂停访问权限', tone: 'amber' },
    { key: 'roles', label: '角色类型', value: roleCount, sub: '已分配角色数', tone: 'navy' }
  ]
})

const columns = [
  { key: 'username', label: '管理员账号', width: '210px' },
  { key: 'role', label: '所属角色', width: '140px' },
  { key: 'lastLoginAt', label: '最近登录', width: '185px' },
  { key: 'status', label: '账号状态', width: '110px' },
  { key: 'actions', label: '操作', width: '100px' }
]

const filteredAdmins = computed(() =>
  admins.value.filter(a => {
    if (statusFilter.value && a.status !== statusFilter.value) return false
    const q = searchQuery.value.trim().toLowerCase()
    if (!q) return true
    return (a.username || '').toLowerCase().includes(q)
      || roleLabel(a.role).toLowerCase().includes(q)
  })
)

const paginatedAdmins = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredAdmins.value.slice(start, start + pageSize)
})

watch([searchQuery, statusFilter], () => {
  currentPage.value = 1
})

function formatTime(v) {
  if (!v) return '-'
  const s = String(v).replace('T', ' ')
  return s.length > 19 ? s.slice(0, 19) : s
}

function roleClass(r) {
  const map = { super_admin: 'super', operator: 'ops', cs: 'cs', tech: 'tech', finance: 'fin' }
  return map[r] || ''
}

function roleLabel(r) {
  const map = {
    super_admin: '超级管理员',
    operator: '运营管理员',
    cs: '客服管理员',
    tech: '技术管理员',
    finance: '财务管理员'
  }
  return map[r] || r
}

function openAdd() {
  form.value = { username: '', password: '', role: 'operator' }
  formError.value = ''
  showModal.value = true
}

async function loadAdmins() {
  try {
    admins.value = await get('/admin/auth/list')
  } catch (e) {
    console.error('加载管理员失败:', e)
    toast(toErrorMessage(e, ERROR_MESSAGES.LOAD_FAILED), { tone: 'danger' })
  }
}

async function saveAdmin() {
  const username = (form.value.username || '').trim()
  const password = form.value.password || ''
  formError.value = ''
  if (!username || !password) {
    formError.value = '请填写用户名和密码'
    return
  }
  if (password.length < 6) {
    formError.value = '密码至少 6 位'
    return
  }
  saving.value = true
  try {
    await post('/admin/auth/create', {
      username,
      password,
      role: form.value.role || 'operator'
    })
    showModal.value = false
    toast('管理员已创建', { tone: 'success' })
    await loadAdmins()
  } catch (e) {
    formError.value = toErrorMessage(e, ERROR_MESSAGES.ADD_FAILED)
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row) {
  const action = row.status === 'enabled' ? '禁用' : '启用'
  const ok = await confirmDialog(`确定${action}管理员「${row.username}」？`, {
    title: `${action}管理员`,
    tone: action === '禁用' ? 'warn' : 'info',
    confirmText: action
  })
  if (!ok) return
  try {
    const newStatus = row.status === 'enabled' ? 'disabled' : 'enabled'
    await post(`/admin/auth/${row.username}/status`, { status: newStatus })
    toast(`已${action}`, { tone: 'success' })
    await loadAdmins()
  } catch (e) {
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.OPERATION_FAILED), { title: '操作失败', tone: 'danger' })
  }
}

async function deleteAdmin(row) {
  const ok = await confirmDialog(`确定删除管理员「${row.username}」？`, {
    title: '删除管理员',
    tone: 'danger',
    confirmText: '删除'
  })
  if (!ok) return
  try {
    await del(`/admin/auth/${row.username}`)
    toast('已删除', { tone: 'success' })
    await loadAdmins()
  } catch (e) {
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.DELETE_FAILED), { title: '删除失败', tone: 'danger' })
  }
}

onMounted(loadAdmins)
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
  width: 300px;
  min-width: 240px;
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

.admin-cell {
  display: flex;
  align-items: center;
  gap: 11px;
}

.admin-avatar {
  width: 36px;
  height: 36px;
  border-radius: 9px;
  color: var(--primary-dark);
  background: var(--primary-ghost);
  border: 1px solid rgba(20, 130, 245, 0.14);
  display: grid;
  place-items: center;
  font-family: 'Outfit', sans-serif;
  font-weight: 700;
  font-size: 0.88rem;
  flex-shrink: 0;
}

.admin-meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.admin-name {
  font-weight: 600;
  color: var(--text-heading);
}

.builtin-tag {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--bg-muted);
  color: var(--text-tertiary);
  font-size: 0.7rem;
  font-weight: 500;
}

.role-badge {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 6px;
  font-size: 0.78rem;
  font-weight: 500;
}

.role-badge.super {
  background: rgba(11, 36, 71, 0.08);
  color: var(--text-heading);
}

.role-badge.ops {
  background: var(--primary-ghost);
  color: var(--primary-dark);
}

.role-badge.cs {
  background: var(--accent-soft);
  color: var(--text-mint);
}

.role-badge.tech {
  background: var(--accent-amber-soft);
  color: var(--text-amber);
}

.role-badge.fin {
  background: rgba(217, 62, 62, 0.08);
  color: var(--text-red);
}

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--text-secondary);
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

.protected-text {
  font-size: 0.78rem;
  color: var(--text-tertiary);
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

.form-error {
  grid-column: 1 / -1;
  margin: 0;
  padding: 9px 12px;
  border-radius: 8px;
  background: rgba(217, 62, 62, 0.08);
  color: var(--text-red);
  font-size: 0.84rem;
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
    min-width: 0;
  }
}
</style>
