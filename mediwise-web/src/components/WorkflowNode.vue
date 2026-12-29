<template>
  <div
    class="wf-node"
    :class="[
      `role-${roleGroup}`,
      {
        selected,
        related: data.related,
        dimmed: data.dimmed
      }
    ]"
  >
    <Handle type="target" :position="Position.Left" class="wf-handle" />

    <div class="wf-node__bar" aria-hidden="true"></div>

    <div class="wf-node__head">
      <span class="wf-node__icon" aria-hidden="true" v-html="icon"></span>
      <div class="wf-node__titles">
        <div class="wf-node__meta">
          <span class="wf-node__kind">{{ typeLabel }}</span>
          <code class="wf-node__id">{{ data.id }}</code>
        </div>
        <strong class="wf-node__title" :title="data.title">{{ data.title }}</strong>
      </div>
    </div>

    <div v-if="rows.length" class="wf-node__body">
      <div v-for="row in rows" :key="row.label" class="wf-kv">
        <span class="wf-kv__k">{{ row.label }}</span>
        <span class="wf-kv__v" :title="row.value">{{ row.value }}</span>
      </div>
    </div>

    <Handle type="source" :position="Position.Right" class="wf-handle" />
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { Handle, Position } from '@xyflow/vue'

const props = defineProps({
  data: { type: Object, required: true },
  selected: Boolean
})

const labels = {
  start: '触发器',
  end: '输出',
  router: '意图路由',
  agent: '智能体',
  db: 'MySQL 查询',
  retrieval: '向量检索',
  confirm: '用户交互',
  card: '业务卡片',
  llm: '大模型',
  tool: '工具调用',
  action: '业务执行'
}

const icons = {
  start: '<path d="M8 5v14l11-7z"/>',
  router: '<path d="M4 6h10m0 0-3-3m3 3-3 3M20 18H10m0 0 3-3m-3 3 3 3"/>',
  agent: '<rect x="4" y="7" width="16" height="12" rx="3"/><path d="M12 3v4M9 12h.01M15 12h.01M9 15.5h6"/>',
  db: '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M3 9h18M9 9v11M15 13h2M15 16h2"/>',
  retrieval: '<ellipse cx="12" cy="5.5" rx="7.5" ry="2.8"/><path d="M4.5 5.5v6.5c0 1.55 3.36 2.8 7.5 2.8s7.5-1.25 7.5-2.8V5.5M4.5 12v6.5c0 1.55 3.36 2.8 7.5 2.8s7.5-1.25 7.5-2.8V12"/>',
  confirm: '<path d="M20 11.5a8 8 0 01-8.5 8 9 9 0 01-3.8-.85L4 20l1.4-3.7A7.8 7.8 0 014 11.5a8 8 0 0116 0z"/><path d="M8.5 11h7M8.5 14.5h4.5"/>',
  card: '<rect x="3.5" y="4.5" width="17" height="15" rx="2.5"/><path d="M3.5 9.5h17M7.5 13.5h5M7.5 16.5h8"/>',
  llm: '<path d="M12 3.5l2.1 5.4 5.4 2.1-5.4 2.1L12 18.5l-2.1-5.4-5.4-2.1 5.4-2.1L12 3.5z"/>',
  tool: '<path d="M14.7 6.3a4 4 0 00-5.4 5.4L4.5 16.5V19.5h3l4.8-4.8a4 4 0 005.4-5.4l-2.2 2.2-2-2 1.2-3.2z"/>',
  action: '<path d="M13 3L5 13.5h6.5L10.5 21 19 10.5h-6.5L13 3z"/>',
  end: '<path d="M5 12h14m-5-5 5 5-5 5"/>'
}

// 将 10 种节点归类为 5 组临床语义色，便于在画布中快速识别链路角色
const roleGroup = computed(() => {
  const t = props.data.type
  if (t === 'start' || t === 'end') return 'io'
  if (t === 'db') return 'mysql'
  if (t === 'retrieval') return 'retrieval'
  if (t === 'confirm' || t === 'card') return 'interact'
  if (t === 'tool' || t === 'action') return 'exec'
  return 'ai'
})

const typeLabel = computed(() => labels[props.data.type] || props.data.type || '节点')
const icon = computed(
  () => `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">${icons[props.data.type] || icons.agent}</svg>`
)

// 提取最多 2 条标准化核心属性，保持画布节点高度齐整、信息可读
const rows = computed(() => {
  const c = props.data.config || {}
  const list = []
  if (c.model) list.push({ label: '模型', value: c.model })
  if (c.agentModel) list.push({ label: '模型', value: c.agentModel })
  if (c.topK != null) {
    const th = c.similarityThreshold != null ? ` · ≥${c.similarityThreshold}` : ''
    list.push({ label: '召回', value: `Top ${c.topK}${th}` })
  }
  if (c.collection) list.push({ label: '集合', value: c.collection })
  if (c.candidateCount != null) {
    list.push({ label: '候选', value: c.broadMatchScore != null ? `${c.candidateCount} 项 · ≥${c.broadMatchScore}` : `最多 ${c.candidateCount} 项` })
  }
  if (c.dataSource) list.push({ label: '数据源', value: c.dataSource })
  if (c.table) list.push({ label: '表', value: c.table })
  if (c.tools) {
    const count = String(c.tools).split('/').map(v => v.trim()).filter(Boolean).length
    list.push({ label: '工具', value: `${count} 个已绑定` })
  }
  if (c.endpoint) list.push({ label: '接口', value: c.endpoint })
  if (c.api) list.push({ label: '接口', value: c.api })
  if (!list.length && props.data.subtitle) {
    list.push({ label: '摘要', value: props.data.subtitle })
  }
  return list.slice(0, 2)
})
</script>

<style scoped>
.wf-node {
  position: relative;
  width: 244px;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: var(--bg-card);
  color: var(--text-heading);
  box-shadow: 0 1px 3px rgba(11, 36, 71, 0.05), 0 4px 12px rgba(11, 36, 71, 0.04);
  overflow: hidden;
  transition:
    border-color 160ms var(--ease-out),
    box-shadow 160ms var(--ease-out),
    transform 160ms var(--ease-out),
    opacity 180ms var(--ease-out);
}

.wf-node:hover {
  border-color: var(--primary-light);
  box-shadow: 0 6px 20px rgba(11, 36, 71, 0.09);
  transform: translateY(-1px);
}

.wf-node.related {
  border-color: var(--primary-light);
}

.wf-node.selected {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-glow), 0 8px 22px rgba(20, 130, 245, 0.14);
}

.wf-node.dimmed {
  opacity: 0.24;
}

/* 顶部 3px 角色色条 */
.wf-node__bar {
  height: 3px;
  width: 100%;
  background: var(--primary);
}
.role-io .wf-node__bar { background: var(--dot-navy); }
.role-ai .wf-node__bar { background: var(--primary); }
.role-mysql .wf-node__bar { background: #2563eb; }
.role-retrieval .wf-node__bar { background: var(--accent); }
.role-interact .wf-node__bar { background: var(--accent-amber); }
.role-exec .wf-node__bar { background: #0284c7; }

.wf-node__head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 13px 10px;
}

.wf-node__icon {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  color: var(--primary-dark);
  background: var(--primary-ghost);
}
.role-io .wf-node__icon { color: var(--text-heading); background: rgba(11, 36, 71, 0.07); }
.role-mysql .wf-node__icon { color: var(--text-blue-strong); background: rgba(37, 99, 235, 0.1); }
.role-retrieval .wf-node__icon { color: var(--text-mint); background: var(--accent-soft); }
.role-interact .wf-node__icon { color: var(--text-amber); background: var(--accent-amber-soft); }
.role-exec .wf-node__icon { color: var(--text-blue-strong); background: rgba(2, 132, 199, 0.1); }

.wf-node__icon :deep(svg) {
  width: 16px;
  height: 16px;
}

.wf-node__titles {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.wf-node__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.wf-node__kind {
  font-size: 10px;
  font-weight: 600;
  color: var(--text-tertiary);
  letter-spacing: 0.02em;
}

.wf-node__id {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 10px;
  color: var(--text-tertiary);
  max-width: 104px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wf-node__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-heading);
  line-height: 1.25;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.wf-node__body {
  padding: 8px 13px 10px;
  border-top: 1px solid var(--border-light);
  background: var(--bg-subtle);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wf-kv {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: 11px;
  line-height: 1.45;
}

.wf-kv__k {
  color: var(--text-tertiary);
  flex-shrink: 0;
}

.wf-kv__v {
  color: var(--text-secondary);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 11px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wf-handle {
  width: 8px;
  height: 8px;
  border: 2px solid var(--bg-card);
  background: #9db3c4;
  transition: background 150ms;
}

.wf-node.selected .wf-handle,
.wf-node.related .wf-handle {
  background: var(--primary);
}
</style>
