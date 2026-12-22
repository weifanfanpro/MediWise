<template>
  <div class="workflow-node" :class="[`tone-${data.type}`, { selected, dimmed: data.dimmed }]">
    <Handle type="target" :position="Position.Left" class="node-handle" />
    <div class="node-heading">
      <span class="node-icon" v-html="icon" />
      <div class="node-name">
        <span class="node-kind">{{ typeLabel }}</span>
        <strong>{{ data.title }}</strong>
      </div>
      <span v-if="data.dirty" class="draft-dot" title="有未发布修改" />
    </div>
    <div class="node-summary">
      <div v-if="primaryValue" class="summary-row">
        <span>{{ primaryLabel }}</span>
        <strong :title="primaryValue">{{ primaryValue }}</strong>
      </div>
      <div v-if="data.config?.collection" class="summary-row">
        <span>知识库</span><strong>{{ data.config.collection }}</strong>
      </div>
      <div v-if="data.prompt" class="prompt-preview">{{ data.prompt }}</div>
      <div v-if="data.config?.tools" class="meta-row">
        <span>{{ tools.length }} 个工具</span><i>·</i><span>MCP {{ data.config?.mcp?.includes('未接入') ? '未接入' : '已接入' }}</span>
      </div>
    </div>
    <Handle type="source" :position="Position.Right" class="node-handle" />
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { Handle, Position } from '@xyflow/vue'

const props = defineProps({ data: { type: Object, required: true }, selected: Boolean })
const labels = { start: '触发器', end: '输出', router: '意图路由', agent: '智能体', retrieval: '知识检索', confirm: '用户交互', card: '业务卡片', llm: '大模型', tool: '工具调用', action: '业务执行' }
const icons = {
  start: '<path d="M8 5v14l11-7z"/>',
  router: '<path d="M4 6h10m0 0-3-3m3 3-3 3M20 18H10m0 0 3-3m-3 3 3 3M6 14a2 2 0 1 0 0-4 2 2 0 0 0 0 4zm12 0a2 2 0 1 0 0-4 2 2 0 0 0 0 4z"/>',
  agent: '<rect x="4" y="7" width="16" height="13" rx="3"/><path d="M12 3v4M8 12h.01M16 12h.01M8 16h8"/>',
  retrieval: '<ellipse cx="12" cy="5" rx="8" ry="3"/><path d="M4 5v7c0 1.7 3.6 3 8 3s8-1.3 8-3V5M4 12v7c0 1.7 3.6 3 8 3s8-1.3 8-3v-7"/>',
  confirm: '<path d="M21 11.5a8.4 8.4 0 0 1-9 8.5 9.5 9.5 0 0 1-4-.9L3 21l1.8-4.5A8.3 8.3 0 0 1 3 11.5a8.4 8.4 0 0 1 9-8.5 8.4 8.4 0 0 1 9 8.5z"/><path d="M8 11h8M8 15h5"/>',
  card: '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M3 9h18M7 13h6M7 16h9"/>',
  llm: '<path d="m12 3 2.3 5.7L20 11l-5.7 2.3L12 19l-2.3-5.7L4 11l5.7-2.3L12 3z"/>',
  tool: '<path d="m14.7 6.3 3-3a4 4 0 0 1-5 5L5 16v3h3l7.7-7.7a4 4 0 0 1 5-5l-3 3"/>',
  action: '<path d="M13 2 4 14h7l-1 8 9-12h-7l1-8z"/>',
  end: '<path d="M5 12h14m-5-5 5 5-5 5"/>'
}
const typeLabel = computed(() => labels[props.data.type] || props.data.type)
const icon = computed(() => `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">${icons[props.data.type] || icons.agent}</svg>`)
const tools = computed(() => String(props.data.config?.tools || '').split('/').map(v => v.trim()).filter(Boolean))
const primaryLabel = computed(() => props.data.type === 'router' ? '模型' : props.data.type === 'retrieval' ? '检索' : '配置')
const primaryValue = computed(() => {
  const c = props.data.config || {}
  if (c.model) return c.model
  if (c.topK != null) return `Top ${c.topK} · 阈值 ${c.similarityThreshold ?? '默认'}`
  if (c.candidateCount != null) return `${c.candidateCount} 个候选 · ${c.broadMatchScore} 分`
  if (c.question) return c.question
  if (c.endpoint) return c.endpoint
  return props.data.subtitle
})
</script>

<style scoped>
.workflow-node { width: 248px; background: #fff; border: 1px solid #dce5ee; border-radius: 12px; box-shadow: 0 3px 12px rgba(15,36,56,.06); color: #0f2438; transition: border-color .15s, box-shadow .15s, transform .15s; overflow: hidden; }
.workflow-node:hover { border-color: #8eb7db; box-shadow: 0 7px 22px rgba(15,36,56,.11); transform: translateY(-2px); }
.workflow-node.selected { border-color: #2f7fd1; box-shadow: 0 0 0 2px rgba(47,127,209,.16), 0 8px 24px rgba(15,36,56,.1); }
.workflow-node.dimmed { opacity: .22; }
.node-heading { display: flex; align-items: center; gap: 10px; padding: 13px 14px 10px; }
.node-icon { width: 32px; height: 32px; border-radius: 9px; display: grid; place-items: center; flex: 0 0 auto; color: #2f7fd1; background: #eef5fb; }
.node-icon :deep(svg) { width: 18px; height: 18px; }
.tone-retrieval .node-icon { color: #168d80; background: #eaf8f5; }
.tone-confirm .node-icon { color: #b67720; background: #fff6e8; }
.tone-tool .node-icon { color: #b45b35; background: #fff1eb; }
.tone-router .node-icon, .tone-llm .node-icon { color: #376fc0; background: #eef3ff; }
.node-name { min-width: 0; display: flex; flex-direction: column; gap: 2px; }
.node-kind { font-size: 10px; line-height: 1; color: #8396a8; }
.node-name strong { font-size: 13px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.draft-dot { width: 7px; height: 7px; border-radius: 50%; background: #d9922f; margin-left: auto; }
.node-summary { padding: 0 14px 11px; }
.summary-row { display: flex; gap: 8px; font-size: 11px; line-height: 1.5; }
.summary-row span { color: #8396a8; flex: 0 0 auto; }
.summary-row strong { font-weight: 500; color: #4a6074; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.prompt-preview { margin-top: 8px; padding: 7px 8px; border-radius: 6px; background: #f6f8fa; color: #667b8e; font-size: 10px; line-height: 1.55; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.tool-preview { display: flex; flex-wrap: wrap; gap: 4px; }
.tool-preview span { padding: 2px 5px; border: 1px solid #e1e9ef; border-radius: 4px; color: #526a7d; font: 9px Consolas,monospace; }
.mcp-row { display: flex; align-items: center; gap: 5px; margin-top: 7px; font-size: 10px; color: #8396a8; }
.mcp-badge { color: #376fc0; background: #eef3ff; border-radius: 4px; padding: 1px 4px; font-size: 9px; font-weight: 700; }
.node-footer { display: flex; align-items: center; gap: 5px; border-top: 1px solid #edf2f6; padding: 7px 14px; color: #8396a8; font-size: 10px; }
.status-dot { width: 5px; height: 5px; background: #1fa89a; border-radius: 50%; }
.edit-hint { margin-left: auto; opacity: 0; transition: opacity .15s; }
.workflow-node:hover .edit-hint, .selected .edit-hint { opacity: 1; }
.node-handle { width: 8px; height: 8px; border: 2px solid #fff; background: #9db3c4; }
.workflow-node { width: 232px; border-radius: 10px; border-color: #dce3e8; box-shadow: 0 1px 3px rgba(23,39,51,.05), 0 5px 14px rgba(23,39,51,.04); }
.workflow-node:hover { border-color: #a9bac6; box-shadow: 0 2px 4px rgba(23,39,51,.05), 0 8px 20px rgba(23,39,51,.08); }
.workflow-node.selected { border-color: #377ba8; box-shadow: 0 0 0 2px rgba(55,123,168,.13), 0 8px 20px rgba(23,39,51,.08); }
.node-heading { padding: 12px 13px 9px; gap: 9px; }.node-icon { width: 28px; height: 28px; border-radius: 7px; color: #4d6c82; background: #edf2f5; }.node-icon :deep(svg) { width: 16px; height: 16px; }
.tone-retrieval .node-icon, .tone-confirm .node-icon, .tone-tool .node-icon, .tone-router .node-icon, .tone-llm .node-icon { color: #4d6c82; background: #edf2f5; }
.node-kind { font-size: 11px; color: #748693; }.node-name strong { font-size: 13px; color: #172733; letter-spacing: -.01em; }
.node-summary { padding: 0 13px 12px; }.summary-row { font-size: 12px; }.summary-row span { color: #748693; }.summary-row strong { color: #405563; }
.prompt-preview { margin-top: 8px; padding: 7px 8px; border-radius: 5px; background: #f6f8f9; color: #657885; font-size: 12px; line-height: 1.55; }
.stats-row, .meta-row { display: flex; align-items: center; gap: 5px; margin-top: 8px; color: #748693; font-size: 12px; }.meta-row i { font-style: normal; }
.tool-preview, .mcp-row { display: none; }
</style>
