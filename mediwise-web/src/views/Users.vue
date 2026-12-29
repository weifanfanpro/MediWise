<template>
  <div class="page-shell">
    <!-- 顶部 4 列临床指标卡 -->
    <section class="page-metrics" aria-label="用户概览">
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
      title="用户档案列表"
      subtitle="管理 App 注册用户基础资料、会员等级与账号启用状态"
      :columns="columns"
      :data="paginatedUsers"
      :show-pagination="true"
      :current-page="currentPage"
      :page-size="pageSize"
      :total="filteredUsers.length"
      @page-change="currentPage = $event"
    >
      <template #filters>
        <div class="filters-bar">
          <div class="filters-left">
            <div class="search-box">
              <svg class="search-box__icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <circle cx="9" cy="9" r="5.5" />
                <path d="M13.5 13.5L17 17" />
              </svg>
              <input
                v-model="searchQuery"
                type="text"
                placeholder="搜索账号 / 昵称 / 手机 / 邮箱 / ID…"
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

            <!-- 自定义会员等级下拉框 -->
            <div ref="levelDropdownRef" class="custom-select" :class="{ open: levelOpen }">
              <button
                type="button"
                class="custom-select__trigger"
                :aria-expanded="levelOpen"
                aria-haspopup="listbox"
                @click="levelOpen = !levelOpen"
                @keydown.escape="levelOpen = false"
              >
                <span class="custom-select__value" :class="{ placeholder: !levelFilter }">
                  {{ currentLevelLabel }}
                </span>
                <svg class="custom-select__arrow" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                  <path d="M6 8l4 4 4-4" />
                </svg>
              </button>
              <transition name="dropdown">
                <ul v-if="levelOpen" class="custom-select__menu" role="listbox">
                  <li
                    v-for="opt in levelOptions"
                    :key="opt.value"
                    role="option"
                    :aria-selected="levelFilter === opt.value"
                    class="custom-select__option"
                    :class="{ active: levelFilter === opt.value }"
                    @click="selectLevel(opt.value)"
                  >
                    <span>{{ opt.label }}</span>
                    <svg v-if="levelFilter === opt.value" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" width="14" height="14" aria-hidden="true">
                      <path d="M4.5 10.5l3.5 3.5 7.5-8" />
                    </svg>
                  </li>
                </ul>
              </transition>
            </div>
          </div>

          <SegmentedControl
            v-model="statusFilter"
            :options="statusOptions"
            aria-label="按账号状态筛选"
          />
        </div>
      </template>

      <template #cell-nickName="{ row }">
        <div class="user-cell">
          <img v-if="row.avatarUrl" :src="row.avatarUrl" class="user-avatar-img" alt="" />
          <div v-else class="user-avatar">{{ (row.nickName || row.account || '?')[0] }}</div>
          <div class="user-meta">
            <span class="user-name">{{ row.nickName || '未设置昵称' }}</span>
            <span class="user-account">{{ row.id }}</span>
          </div>
        </div>
      </template>

      <template #cell-account="{ value }">
        <span class="mono-text">{{ value || '-' }}</span>
      </template>

      <template #cell-phone="{ value }">
        <span class="mono-text">{{ value || '-' }}</span>
      </template>

      <template #cell-email="{ value }">
        <span class="ellipsis" :title="value || ''">{{ value || '-' }}</span>
      </template>

      <template #cell-gender="{ value }">
        <span class="gender-text">{{ genderLabel(value) }}</span>
      </template>

      <template #cell-memberLevel="{ value }">
        <span class="level-badge" :class="value || 'normal'">{{ levelLabel(value) }}</span>
      </template>

      <template #cell-status="{ value }">
        <span class="pill-badge" :class="value === 'active' ? 'pill-badge--mint' : 'pill-badge--neutral'">
          <span class="pill-dot" aria-hidden="true"></span>
          {{ value === 'active' ? '正常' : '已禁用' }}
        </span>
      </template>

      <template #cell-createdAt="{ value }">
        <span class="mono-text">{{ formatTime(value) }}</span>
      </template>

      <template #cell-updatedAt="{ value }">
        <span class="mono-text">{{ formatTime(value) }}</span>
      </template>

      <template #cell-lastLoginAt="{ value }">
        <span class="mono-text">{{ formatTime(value) }}</span>
      </template>

      <template #cell-actions="{ row }">
        <div class="action-btns">
          <button
            type="button"
            class="icon-btn"
            :title="row.status === 'active' ? '禁用账号' : '启用账号'"
            @click="toggleStatus(row)"
          >
            <svg v-if="row.status === 'active'" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <circle cx="10" cy="10" r="7" />
              <path d="M5.5 5.5l9 9" />
            </svg>
            <svg v-else viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <circle cx="10" cy="10" r="7" />
              <path d="M7.2 10.2l2 2 3.8-4.2" />
            </svg>
          </button>
          <button type="button" class="icon-btn danger" title="删除用户" @click="deleteUser(row)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path d="M4.5 6h11M8 6V4.5A1.5 1.5 0 019.5 3h1A1.5 1.5 0 0112 4.5V6m-6 0l.7 9.5A1.5 1.5 0 008.2 17h3.6a1.5 1.5 0 001.5-1.5L14 6" />
            </svg>
          </button>
        </div>
      </template>
    </DataTable>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onUnmounted } from 'vue'
import DataTable from '../components/DataTable.vue'
import SegmentedControl from '../components/SegmentedControl.vue'
import { get, post, del } from '@/utils/request'
import { confirmDialog, alertDialog, toast } from '@/utils/dialog'
import { ERROR_MESSAGES, toErrorMessage } from '@/utils/errorMessage'

const users = ref([])
const searchQuery = ref('')
const statusFilter = ref('')
const levelFilter = ref('')
const levelOpen = ref(false)
const levelDropdownRef = ref(null)
const currentPage = ref(1)
const pageSize = 10

const statusOptions = [
  { value: '', label: '全部' },
  { value: 'active', label: '正常' },
  { value: 'disabled', label: '已禁用' }
]

const levelOptions = [
  { value: '', label: '全部会员等级' },
  { value: 'normal', label: '普通会员' },
  { value: 'silver', label: '白银会员' },
  { value: 'gold', label: '黄金会员' },
  { value: 'diamond', label: '钻石会员' }
]

const currentLevelLabel = computed(
  () => levelOptions.find(o => o.value === levelFilter.value)?.label || '全部会员等级'
)

const summary = computed(() => {
  const total = users.value.length
  const active = users.value.filter(u => u.status === 'active').length
  const disabled = users.value.filter(u => u.status === 'disabled').length
  const vip = users.value.filter(u => u.memberLevel && u.memberLevel !== 'normal').length
  return [
    { key: 'total', label: '用户总数', value: total, sub: '注册账号总量', tone: 'blue' },
    { key: 'active', label: '正常用户', value: active, sub: '可正常登录使用', tone: 'mint' },
    { key: 'disabled', label: '已禁用', value: disabled, sub: '已限制访问', tone: 'amber' },
    { key: 'vip', label: '高等级会员', value: vip, sub: '白银及以上等级', tone: 'navy' }
  ]
})

/** 与 users 表 / AdminUserResponse 对齐（不含 password_hash） */
const columns = [
  { key: 'nickName', label: '昵称 / ID', width: '210px' },
  { key: 'account', label: '登录账号', width: '130px' },
  { key: 'phone', label: '手机号', width: '130px' },
  { key: 'email', label: '邮箱', width: '170px' },
  { key: 'gender', label: '性别', width: '70px' },
  { key: 'memberLevel', label: '会员等级', width: '96px' },
  { key: 'status', label: '状态', width: '96px' },
  { key: 'createdAt', label: '创建时间', width: '165px' },
  { key: 'updatedAt', label: '更新时间', width: '165px' },
  { key: 'lastLoginAt', label: '最近登录', width: '165px' },
  { key: 'actions', label: '操作', width: '96px' }
]

const filteredUsers = computed(() =>
  users.value.filter(u => {
    if (searchQuery.value) {
      const q = searchQuery.value.trim().toLowerCase()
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

const paginatedUsers = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredUsers.value.slice(start, start + pageSize)
})

watch([searchQuery, statusFilter, levelFilter], () => {
  currentPage.value = 1
})

function selectLevel(val) {
  levelFilter.value = val
  levelOpen.value = false
}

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
    toast(toErrorMessage(e, ERROR_MESSAGES.LOAD_FAILED), { tone: 'danger' })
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
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.OPERATION_FAILED), { title: '操作失败', tone: 'danger' })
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
    await alertDialog(toErrorMessage(e, ERROR_MESSAGES.DELETE_FAILED), { title: '删除失败', tone: 'danger' })
  }
}

function onDocClick(e) {
  if (levelDropdownRef.value && !levelDropdownRef.value.contains(e.target)) {
    levelOpen.value = false
  }
}

onMounted(() => {
  loadUsers()
  document.addEventListener('click', onDocClick)
})

onUnmounted(() => {
  document.removeEventListener('click', onDocClick)
})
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

.filters-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
  width: 360px;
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

.custom-select {
  position: relative;
  min-width: 148px;
}

.custom-select__trigger {
  width: 100%;
  height: 36px;
  padding: 0 10px 0 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  background: var(--bg-card);
  color: var(--text-heading);
  font-size: 0.85rem;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  transition: border-color var(--duration-fast), box-shadow var(--duration-fast);
}

.custom-select__trigger:hover {
  border-color: var(--border-hover);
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
  background: var(--bg-card);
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
  color: var(--text-heading);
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

.user-cell {
  display: flex;
  align-items: center;
  gap: 11px;
}

.user-avatar,
.user-avatar-img {
  width: 36px;
  height: 36px;
  border-radius: 9px;
  flex-shrink: 0;
  border: 1px solid var(--border-light);
}

.user-avatar {
  color: var(--primary-dark);
  background: var(--primary-ghost);
  display: grid;
  place-items: center;
  font-family: 'Outfit', sans-serif;
  font-weight: 600;
  font-size: 0.88rem;
}

.user-avatar-img {
  object-fit: cover;
  background: var(--bg-muted);
}

.user-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.user-name {
  font-weight: 600;
  color: var(--text-heading);
}

.user-account {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.72rem;
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 150px;
}

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--text-secondary);
}

.ellipsis {
  display: inline-block;
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

.gender-text {
  color: var(--text-secondary);
  font-size: 0.84rem;
}

.level-badge {
  display: inline-block;
  padding: 2px 9px;
  border-radius: 6px;
  font-size: 0.78rem;
  font-weight: 500;
  background: var(--bg-muted);
  color: var(--text-secondary);
}

.level-badge.silver {
  background: var(--bg-muted);
  color: var(--text-secondary);
}

.level-badge.gold {
  background: var(--accent-amber-soft);
  color: var(--text-amber);
}

.level-badge.diamond {
  background: var(--primary-ghost);
  color: var(--primary-dark);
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
