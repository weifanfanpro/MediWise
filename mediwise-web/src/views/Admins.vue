<template>
  <div class="page-shell">
    <div class="metric-strip">
      <div class="metric-item" v-for="s in summary" :key="s.label">
        <span class="metric-value">{{ s.value }}</span>
        <span class="metric-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="管理员列表"
      subtitle="系统管理员账号与角色"
      :columns="columns"
      :data="admins"
      :show-pagination="false"
    >
      <template #actions>
        <button v-if="appStore.isSuperAdmin" class="btn btn-primary" @click="openAdd">
          <svg viewBox="0 0 20 20" fill="currentColor" width="16" height="16"><path d="M10 3a1 1 0 011 1v5h5a1 1 0 110 2h-5v5a1 1 0 11-2 0v-5H4a1 1 0 110-2h5V4a1 1 0 011-1z"/></svg>
          添加管理员
        </button>
      </template>

      <template #cell-username="{ row }">
        <div class="admin-cell">
          <div class="admin-avatar">{{ (row.username || '?')[0] }}</div>
          <span class="admin-name">{{ row.username }}</span>
        </div>
      </template>

      <template #cell-role="{ value }">
        <span class="role-badge" :class="roleClass(value)">{{ roleLabel(value) }}</span>
      </template>

      <template #cell-status="{ value }">
        <span class="status-badge" :class="value === 'enabled' ? 'active' : 'inactive'">{{ value === 'enabled' ? '正常' : '禁用' }}</span>
      </template>

      <template #cell-lastLoginAt="{ value }">
        <span>{{ value || '-' }}</span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button v-if="appStore.isSuperAdmin && row.username !== 'admin'" class="icon-btn danger" title="删除" @click="deleteAdmin(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M9 2a1 1 0 00-.894.553L7.382 4H4a1 1 0 000 2v10a2 2 0 002 2h8a2 2 0 002-2V6a1 1 0 100-2h-3.382l-.724-1.447A1 1 0 0011 2H9z" clip-rule="evenodd"/></svg>
          </button>
          <button v-if="appStore.isSuperAdmin && row.username !== 'admin'" class="icon-btn" :title="row.status === 'enabled' ? '禁用' : '启用'" @click="toggleStatus(row)">
            <svg v-if="row.status === 'enabled'" viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M10 18a8 8 0 100-16 8 8 0 000 16zM8 7a1 1 0 00-1 1v4a1 1 0 001 1h4a1 1 0 001-1V8a1 1 0 00-1-1H8z" clip-rule="evenodd"/></svg>
            <svg v-else viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M10 18a8 8 0 100-16 8 8 0 000 16zM9.555 7.168A1 1 0 008 8v4a1 1 0 001.555.832l3-2a1 1 0 000-1.664l-3-2z" clip-rule="evenodd"/></svg>
          </button>
        </div>
      </template>
    </DataTable>

    <Teleport to="body">
      <transition name="modal">
        <div v-if="showModal" class="modal-overlay" @click.self="showModal = false">
          <div class="modal">
            <div class="modal-header">
              <h3>添加管理员</h3>
              <button class="modal-close" @click="showModal = false">×</button>
            </div>
            <div class="modal-body">
              <div class="form-grid">
                <div class="form-group">
                  <label>用户名</label>
                  <input v-model="form.username" type="text" placeholder="请输入用户名" class="form-input" />
                </div>
                <div class="form-group">
                  <label>密码</label>
                  <input v-model="form.password" type="password" placeholder="请输入密码" class="form-input" />
                </div>
                <div class="form-group full">
                  <label>角色</label>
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
              <button class="btn btn-ghost" :disabled="saving" @click="showModal = false">取消</button>
              <button class="btn btn-primary" :disabled="saving" @click="saveAdmin">{{ saving ? '保存中…' : '保存' }}</button>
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
import { useAppStore } from '@/stores/app'
import { get, post, del } from '@/utils/request'
import { confirmDialog, alertDialog, toast } from '@/utils/dialog'

const appStore = useAppStore()
const admins = ref([])
const showModal = ref(false)
const saving = ref(false)
const formError = ref('')
// 角色值与后端 AppConstants 一致（super_admin / operator / cs / tech / finance）
const form = ref({ username: '', password: '', role: 'operator' })

const summary = computed(() => [
  { label: '管理员总数', value: admins.value.length },
  { label: '正常状态', value: admins.value.filter(a => a.status === 'enabled').length },
  { label: '已禁用', value: admins.value.filter(a => a.status === 'disabled').length },
  { label: '角色类型', value: new Set(admins.value.map(a => a.role)).size }
])

const columns = [
  { key: 'username', label: '管理员', width: '180px' },
  { key: 'role', label: '角色', width: '130px' },
  { key: 'lastLoginAt', label: '最近登录', width: '180px' },
  { key: 'status', label: '状态', width: '80px' },
  { key: 'actions', label: '操作', width: '80px' }
]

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
    await loadAdmins()
  } catch (e) {
    formError.value = e.message || '添加失败'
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
    await alertDialog(`${action}失败: ` + (e.message || '未知错误'), { title: '操作失败', tone: 'danger' })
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
    await alertDialog('删除失败: ' + (e.message || '未知错误'), { title: '删除失败', tone: 'danger' })
  }
}

onMounted(loadAdmins)
</script>

<style scoped>
.admin-cell { display: flex; align-items: center; gap: 12px; }
.admin-avatar {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  color: var(--primary-dark);
  background: var(--primary-ghost);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
  font-size: 0.9rem;
  flex-shrink: 0;
}
.admin-name { font-weight: 600; color: var(--text-primary); }

.role-badge {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 6px;
  font-size: 0.78rem;
  font-weight: 500;
}
.role-badge.super { background: rgba(27, 95, 168, 0.14); color: #1B5FA8; }
.role-badge.ops { background: var(--primary-ghost); color: var(--primary-dark); }
.role-badge.cs { background: var(--accent-soft); color: #0F7A6E; }
.role-badge.tech { background: var(--accent-amber-soft); color: #B36F14; }
.role-badge.fin { background: rgba(224, 69, 69, 0.1); color: #C03535; }

.form-error {
  grid-column: 1 / -1;
  margin: 0;
  padding: 8px 12px;
  border-radius: 8px;
  background: rgba(224, 69, 69, 0.08);
  color: #C03535;
  font-size: 0.84rem;
}
</style>
