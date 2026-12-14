<template>
  <div class="page-shell">
    <div class="panel adjust-card">
      <header class="adjust-head">
        <h2>积分调整</h2>
        <p>按 App 用户 ID 手动增减积分（与积分商城同一钱包）</p>
      </header>
      <form class="adjust-form" @submit.prevent="submitAdjust">
        <div class="form-group">
          <label for="points-uid">用户 ID</label>
          <input
            id="points-uid"
            v-model="form.userId"
            type="text"
            placeholder="如 app_zhangsan（用户管理里可复制）"
            class="form-input"
          />
        </div>
        <div class="form-group">
          <label for="points-val">积分值</label>
          <input
            id="points-val"
            v-model.number="form.points"
            type="number"
            placeholder="正数增加，负数扣除"
            class="form-input"
          />
          <span class="form-hint">正数为增加积分，负数为扣除积分</span>
        </div>
        <div class="form-group">
          <label for="points-reason">调整原因</label>
          <input
            id="points-reason"
            v-model="form.reason"
            type="text"
            placeholder="请输入调整原因"
            class="form-input"
          />
        </div>
        <button type="submit" class="btn btn-primary" :disabled="loading">
          {{ loading ? '提交中…' : '提交调整' }}
        </button>
      </form>
      <p v-if="message" class="msg" :class="messageType">{{ message }}</p>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue'
import { post } from '@/utils/request'

const form = reactive({ userId: '', points: 0, reason: '' })
const loading = ref(false)
const message = ref('')
const messageType = ref('')

async function submitAdjust() {
  if (!form.userId.trim()) {
    message.value = '请输入用户 ID'
    messageType.value = 'error'
    return
  }
  if (!form.points || form.points === 0) {
    message.value = '积分值不能为0'
    messageType.value = 'error'
    return
  }
  if (!form.reason.trim()) {
    message.value = '请输入调整原因'
    messageType.value = 'error'
    return
  }

  loading.value = true
  message.value = ''
  try {
    await post('/admin/points/adjust', {
      userId: form.userId.trim(),
      points: form.points,
      reason: form.reason.trim()
    })
    message.value = '积分调整成功'
    messageType.value = 'success'
    form.userId = ''
    form.points = 0
    form.reason = ''
  } catch (e) {
    message.value = '调整失败: ' + (e.message || '未知错误')
    messageType.value = 'error'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.adjust-card {
  padding: 28px 30px;
  max-width: 520px;
}
.adjust-head {
  margin-bottom: 22px;
}
.adjust-head h2 {
  margin: 0 0 4px;
  font-size: 1.1rem;
}
.adjust-head p {
  margin: 0;
  font-size: 0.84rem;
  color: var(--text-tertiary);
}

.adjust-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.adjust-form .form-input {
  padding: 10px 14px;
  font-size: 0.9rem;
}

.msg {
  margin-top: 14px;
  padding: 10px 14px;
  border-radius: var(--radius-sm);
  font-size: 0.85rem;
}
.msg.success {
  background: var(--accent-soft);
  color: #0F7A6E;
}
.msg.error {
  background: rgba(224, 69, 69, 0.1);
  color: #C03535;
}
</style>
