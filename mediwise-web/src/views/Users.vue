<template>
  <div class="page-shell">
    <div class="metric-strip">
      <div class="metric-item" v-for="s in summary" :key="s.label">
        <span class="metric-value">{{ s.value }}</span>
        <span class="metric-label">{{ s.label }}</span>
      </div>
    </div>

    <DataTable
      title="用户列表"
      subtitle="对齐 users 表字段（不含密码哈希）"
      :columns="columns"
      :data="filteredUsers"
      :show-pagination="false"
    >
      <template #filters>
        <input v-model="searchQuery" type="text" placeholder="搜索账号 / 昵称 / 手机 / 邮箱 / ID…" class="filter-input" />
        <select v-model="statusFilter" class="filter-select">
          <option value="">全部状态</option>
          <option value="active">正常</option>
          <option value="disabled">禁用</option>
        </select>
        <select v-model="levelFilter" class="filter-select">
          <option value="">全部会员</option>
          <option value="normal">普通</option>
          <option value="silver">白银</option>
          <option value="gold">黄金</option>
          <option value="diamond">钻石</option>
        </select>
      </template>

      <template #cell-nickName="{ row }">
        <div class="user-cell">
          <img v-if="row.avatarUrl" :src="row.avatarUrl" class="user-avatar-img" alt="" />
          <div v-else class="user-avatar">{{ (row.nickName || row.account || '?')[0] }}</div>
          <div class="user-meta">
            <span class="user-name">{{ row.nickName || '未设置' }}</span>
            <span class="user-account">{{ row.id }}</span>
          </div>
        </div>
      </template>

      <template #cell-account="{ value }">
        <span>{{ value || '-' }}</span>
      </template>

      <template #cell-phone="{ value }">
        <span>{{ value || '-' }}</span>
      </template>

      <template #cell-email="{ value }">
        <span class="ellipsis" :title="value || ''">{{ value || '-' }}</span>
      </template>

      <template #cell-gender="{ value }">
        <span>{{ genderLabel(value) }}</span>
      </template>

      <template #cell-memberLevel="{ value }">
        <span class="level-badge" :class="value">{{ levelLabel(value) }}</span>
      </template>

      <template #cell-status="{ value }">
        <span class="status-badge" :class="value === 'active' ? 'active' : 'inactive'">
          {{ value === 'active' ? '正常' : '禁用' }}
        </span>
      </template>

      <template #cell-createdAt="{ value }">
        <span>{{ formatTime(value) }}</span>
      </template>

      <template #cell-updatedAt="{ value }">
        <span>{{ formatTime(value) }}</span>
      </template>

      <template #cell-lastLoginAt="{ value }">
        <span>{{ formatTime(value) }}</span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button class="icon-btn" :title="row.status === 'active' ? '禁用' : '启用'" @click="toggleStatus(row)">
            <svg v-if="row.status === 'active'" viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M10 18a8 8 0 100-16 8 8 0 000 16zM8 7a1 1 0 00-1 1v4a1 1 0 001 1h4a1 1 0 001-1V8a1 1 0 00-1-1H8z" clip-rule="evenodd"/></svg>
            <svg v-else viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M10 18a8 8 0 100-16 8 8 0 000 16zM9.555 7.168A1 1 0 008 8v4a1 1 0 001.555.832l3-2a1 1 0 000-1.664l-3-2z" clip-rule="evenodd"/></svg>
          </button>
          <button class="icon-btn danger" title="删除" @click="deleteUser(row)">
            <svg viewBox="0 0 20 20" fill="currentColor"><path fill-rule="evenodd" d="M9 2a1 1 0 00-.894.553L7.382 4H4a1 1 0 000 2v10a2 2 0 002 2h8a2 2 0 002-2V6a1 1 0 100-2h-3.382l-.724-1.447A1 1 0 0011 2H9z" clip-rule="evenodd"/></svg>
          </button>
        </div>
      </template>
    </DataTable>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import DataTable from '../components/DataTable.vue'
import { get, post, del } from '@/utils/request'
import { confirmDialog, alertDialog, toast } from '@/utils/dialog'

const users = ref([])
const searchQuery = ref('')
const statusFilter = ref('')
const levelFilter = ref('')

const summary = computed(() => [
  { label: '用户总数', value: users.value.length },
  { label: '正常用户', value: users.value.filter(u => u.status === 'active').length },
  { label: '已禁用', value: users.value.filter(u => u.status === 'disabled').length },
  { label: '会员用户', value: users.value.filter(u => u.memberLevel && u.memberLevel !== 'normal').length }
])

/** 与 users 表 / AdminUserResponse 对齐（不含 password_hash） */
const columns = [
  { key: 'nickName', label: '昵称 / ID', width: '200px' },
  { key: 'account', label: '登录账号', width: '120px' },
  { key: 'phone', label: '手机号', width: '120px' },
  { key: 'email', label: '邮箱', width: '160px' },
  { key: 'gender', label: '性别', width: '70px' },
  { key: 'memberLevel', label: '会员等级', width: '90px' },
  { key: 'status', label: '状态', width: '80px' },
  { key: 'createdAt', label: '创建时间', width: '160px' },
  { key: 'updatedAt', label: '更新时间', width: '160px' },
  { key: 'lastLoginAt', label: '最近登录', width: '160px' },
  { key: 'actions', label: '操作', width: '100px' }
]

const filteredUsers = computed(() =>
  users.value.filter(u => {
    if (searchQuery.value) {
      const q = searchQuery.value.toLowerCase()
      const hit =
        (u.nickName || '').toLowerCase().includes(q) ||
        (u.account || '').toLowerCase().includes(q) ||
        (u.id || '').toLowerCase().includes(q) ||
        (u.phone || '').includes(q) ||
        (u.email || '').toLowerCase().includes(q)
      if (!hit) return false
    }
    if (statusFilter.value && u.status !== statusFilter.value) return false
    if (levelFilter.value && (u.memberLevel || 'normal') !== levelFilter.value) return false
    return true
  })
)

function genderLabel(g) {
  return { 0: '未知', 1: '男', 2: '女' }[g] ?? '未知'
}

function levelLabel(l) {
  const map = { normal: '普通', silver: '白银', gold: '黄金', diamond: '钻石' }
  return map[l] || l || '普通'
}

function formatTime(v) {
  if (!v) return '-'
  const s = String(v).replace('T', ' ')
  return s.length > 19 ? s.slice(0, 19) : s
}

async function loadUsers() {
  try {
    users.value = await get('/admin/users/list')
  } catch (e) {
    console.error('加载用户失败:', e)
  }
}

async function toggleStatus(row) {
  const action = row.status === 'active' ? '禁用' : '启用'
  const ok = await confirmDialog(`确定${action}用户「${row.nickName || row.account || row.id}」？`, {
    title: `${action}用户`,
    tone: action === '禁用' ? 'warn' : 'info',
    confirmText: action
  })
  if (!ok) return
  try {
    const newStatus = row.status === 'active' ? 'disabled' : 'active'
    await post(`/admin/users/${row.id}/status`, { status: newStatus })
    toast(`已${action}`, { tone: 'success' })
    await loadUsers()
  } catch (e) {
    await alertDialog(`${action}失败: ` + (e.message || '未知错误'), { title: '操作失败', tone: 'danger' })
  }
}

async function deleteUser(row) {
  const ok = await confirmDialog(`确定删除用户「${row.nickName || row.id}」？此操作不可恢复。`, {
    title: '删除用户',
    tone: 'danger',
    confirmText: '删除'
  })
  if (!ok) return
  try {
    await del(`/admin/users/${row.id}`)
    toast('已删除', { tone: 'success' })
    await loadUsers()
  } catch (e) {
    await alertDialog('删除失败: ' + (e.message || '未知错误'), { title: '删除失败', tone: 'danger' })
  }
}

onMounted(loadUsers)
</script>

<style scoped>
.user-cell { display: flex; align-items: center; gap: 10px; }
.user-avatar,
.user-avatar-img {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  flex-shrink: 0;
}
.user-avatar {
  color: var(--primary-dark);
  background: var(--primary-ghost);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
  font-size: 0.88rem;
}
.user-avatar-img { object-fit: cover; background: var(--bg-muted); }
.user-meta { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.user-name { font-weight: 600; color: var(--text-primary); }
.user-account {
  font-size: 0.72rem;
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 140px;
}
.ellipsis {
  display: inline-block;
  max-width: 150px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

.level-badge {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 6px;
  font-size: 0.78rem;
  font-weight: 500;
  background: var(--primary-ghost);
  color: var(--primary-dark);
}
.level-badge.gold { background: var(--accent-amber-soft); color: #B36F14; }
.level-badge.diamond { background: rgba(27, 95, 168, 0.12); color: #1B5FA8; }
.level-badge.silver { background: var(--bg-muted); color: #6B7280; }
</style>
