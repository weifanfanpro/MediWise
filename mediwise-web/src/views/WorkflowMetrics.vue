<template>
  <div class="page-shell workflow-page">
    <div class="head-row">
      <div>
        <h2>AI 工作流看板</h2>
        <p class="sub">意图分布、路由耗时、药品确认、工具成功率、LLM 调用与用户反馈</p>
      </div>
      <div class="head-actions">
        <router-link to="/agent-workflow-graph" class="link-graph">查看工作流设计图</router-link>
        <select v-model.number="days" class="select" @change="load">
          <option :value="7">最近 7 天</option>
          <option :value="30">最近 30 天</option>
          <option :value="90">最近 90 天</option>
        </select>
        <button class="btn-refresh" :disabled="loading" @click="load">{{ loading ? '刷新中…' : '刷新' }}</button>
      </div>
    </div>
    <p v-if="error" class="err">{{ error }}</p>

    <div class="cards">
      <div class="card"><span>总埋点</span><strong>{{ data.totalTraces ?? '-' }}</strong></div>
      <div class="card"><span>平均路由置信度</span><strong>{{ pct(data.avgRouterConfidence) }}</strong></div>
      <div class="card"><span>药品确认率</span><strong>{{ pct(data.drugConfirmConfirmRate) }}</strong></div>
      <div class="card"><span>工具成功率</span><strong>{{ pct(data.toolSuccessRate) }}</strong></div>
      <div class="card"><span>LLM 成功率</span><strong>{{ pct(data.llm?.successRate) }}</strong></div>
      <div class="card"><span>LLM 平均耗时</span><strong>{{ data.llm?.avgDurationMs ?? '-' }} ms</strong></div>
      <div class="card"><span>LLM Token 合计</span><strong>{{ data.llm?.totalTokens ?? '-' }}</strong></div>
      <div class="card"><span>反馈好评率</span><strong>{{ pct(data.feedback?.positiveRate) }}</strong></div>
    </div>

    <div class="grid">
      <div class="panel">
        <h3>意图分布</h3>
        <table class="tbl">
          <thead><tr><th>意图</th><th>次数</th><th>平均路由耗时</th></tr></thead>
          <tbody>
            <tr v-for="(count, key) in data.intentCounts || {}" :key="key">
              <td>{{ intentLabel(key) }}</td>
              <td>{{ count }}</td>
              <td>{{ data.avgRouteDurationMs?.[key] ?? '-' }} ms</td>
            </tr>
            <tr v-if="!Object.keys(data.intentCounts || {}).length"><td colspan="3" class="empty">暂无数据</td></tr>
          </tbody>
        </table>
      </div>

      <div class="panel">
        <h3>事件统计</h3>
        <table class="tbl">
          <thead><tr><th>事件</th><th>次数</th></tr></thead>
          <tbody>
            <tr v-for="(count, key) in data.eventCounts || {}" :key="key">
              <td>{{ eventLabel(key) }}</td>
              <td>{{ count }}</td>
            </tr>
            <tr v-if="!Object.keys(data.eventCounts || {}).length"><td colspan="2" class="empty">暂无数据</td></tr>
          </tbody>
        </table>
      </div>
    </div>

    <div class="panel" style="margin-top: 16px">
      <h3>当前生效工作流配置</h3>
      <div class="cfg-grid">
        <div v-for="(value, key) in config" :key="key" class="cfg-item">
          <span>{{ key }}</span>
          <code>{{ typeof value === 'object' ? JSON.stringify(value) : value }}</code>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { get } from '../utils/request'

const days = ref(7)
const loading = ref(false)
const error = ref('')
const data = ref({})
const config = ref({})

const INTENT = {
  DRUG_CONSULT: '药品咨询',
  HEALTH_QA: '健康知识问答',
  REMINDER_SETUP: '设置用药提醒',
  CHITCHAT: '闲聊'
}
const EVENT = {
  INTENT: '意图路由',
  ROUTER_CONFIDENCE: '路由置信度',
  ROUTER_FALLBACK: '低置信度兜底',
  DRUG_CANDIDATES: '药品候选检索',
  DRUG_CONFIRM: '药品候选确认',
  GUIDE_STEP: '健康引导步骤',
  REMINDER_PROPOSED: '提醒计划确认',
  REMINDER_CONFIRMED: '提醒最终确认',
  TOOL_CALL: '工具调用',
  LLM_CALL: 'LLM 调用'
}
function intentLabel(key) { return INTENT[key] || key }
function eventLabel(key) { return EVENT[key] || key }
function pct(v) { return v == null ? '-' : `${v}%` }

async function load() {
  loading.value = true
  error.value = ''
  try {
    data.value = await get('/admin/agent/workflow/metrics', { days: days.value })
    config.value = await get('/admin/agent/workflow/config')
  } catch (e) {
    error.value = e.message || '加载失败'
  } finally {
    loading.value = false
  }
}
onMounted(load)
</script>

<style scoped>
.workflow-page { padding: 24px; }
.head-row { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; }
.head-row h2 { margin: 0; }
.sub { color: var(--text-secondary, #667085); margin-top: 6px; font-size: 13px; }
.head-actions { display: flex; gap: 8px; }
.select { padding: 8px 10px; border: 1px solid #d0d5dd; border-radius: 8px; background: #fff; }
.link-graph { padding: 8px 14px; border-radius: 8px; background: #eaf2ff; color: #1677ff; font-size: 13px; text-decoration: none; font-weight: 500; }
.btn-refresh { padding: 8px 16px; border: none; border-radius: 8px; background: #1677ff; color: #fff; cursor: pointer; }
.btn-refresh:disabled { opacity: .6; }
.cards { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-top: 18px; }
.card { background: #fff; border: 1px solid #eaecf0; border-radius: 12px; padding: 16px; display: flex; flex-direction: column; gap: 8px; }
.card span { color: #667085; font-size: 13px; }
.card strong { font-size: 24px; color: #101828; }
.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; margin-top: 16px; }
.panel { background: #fff; border: 1px solid #eaecf0; border-radius: 12px; padding: 16px; }
.panel h3 { margin: 0 0 12px; font-size: 15px; }
.tbl { width: 100%; border-collapse: collapse; font-size: 13px; }
.tbl th, .tbl td { text-align: left; padding: 9px 8px; border-bottom: 1px solid #f2f4f7; }
.tbl th { color: #667085; font-weight: 500; }
.empty { text-align: center; color: #98a2b3; }
.cfg-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px 16px; font-size: 12px; }
.cfg-item { display: flex; justify-content: space-between; gap: 12px; border-bottom: 1px dashed #eaecf0; padding: 6px 0; }
.cfg-item code { color: #344054; word-break: break-all; text-align: right; }
.err { color: #d92d20; margin-top: 10px; }
</style>
