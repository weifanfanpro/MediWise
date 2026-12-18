<template>
  <div class="graph-page">
    <div class="topbar">
      <div>
        <h2>依尼工作流设计图</h2>
        <p class="sub">当前生效的路由、板块处理器、提示词、工具与向量库配置（只读浏览）</p>
      </div>
      <div class="top-actions">
        <div class="vector-chip" v-for="(v, k) in vectorSummary" :key="k">
          <span>{{ k }}</span><strong>{{ v }}</strong>
        </div>
        <div class="zoom-group">
          <button @click="zoom = Math.max(0.6, +(zoom - 0.1).toFixed(1))">－</button>
          <span>{{ Math.round(zoom * 100) }}%</span>
          <button @click="zoom = Math.min(1.4, +(zoom + 0.1).toFixed(1))">＋</button>
          <button class="reset" @click="zoom = 0.9">重置</button>
        </div>
      </div>
    </div>

    <p v-if="error" class="err">{{ error }}</p>

    <div class="workspace">
      <div class="canvas-wrap" ref="canvasWrap">
        <div class="canvas" :style="{ width: canvasW * zoom + 'px', height: canvasH * zoom + 'px' }">
          <div class="zoom-layer" :style="{ transform: `scale(${zoom})`, width: canvasW + 'px', height: canvasH + 'px' }">
            <svg class="edges" :width="canvasW" :height="canvasH">
              <defs>
                <marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
                  <path d="M 0 0 L 10 5 L 0 10 z" fill="#98a2b3" />
                </marker>
              </defs>
              <g v-for="(e, i) in edges" :key="i">
                <path :d="edgePath(e)" fill="none" stroke="#cfd6e4" stroke-width="1.6" marker-end="url(#arrow)" />
                <text
                  :x="(nodeMap[e.source].x + NODE_W + nodeMap[e.target].x) / 2"
                  :y="(nodeMap[e.source].y + nodeMap[e.target].y) / 2 - 6"
                  text-anchor="middle"
                  font-size="10"
                  fill="#667085"
                >{{ e.label }}</text>
              </g>
            </svg>

            <div
              v-for="n in nodes"
              :key="n.id"
              class="node"
              :class="[n.type, { selected: selected?.id === n.id }]"
              :style="{ left: nodeMap[n.id].x + 'px', top: nodeMap[n.id].y + 'px', width: NODE_W + 'px' }"
              @click="selected = n"
            >
              <div class="node-head">
                <span class="node-dot"></span>
                <span class="node-type">{{ typeLabel(n.type) }}</span>
              </div>
              <div class="node-title">{{ n.title }}</div>
              <div class="node-sub">{{ n.subtitle }}</div>
            </div>
          </div>
        </div>
      </div>

      <aside class="inspector">
        <template v-if="selected">
          <div class="insp-head" :class="selected.type">
            <span class="insp-badge">{{ typeLabel(selected.type) }}</span>
            <h3>{{ selected.title }}</h3>
            <p>{{ selected.subtitle }}</p>
          </div>
          <div class="insp-section">
            <h4>节点说明</h4>
            <p class="desc">{{ selected.description }}</p>
          </div>
          <div class="insp-section" v-if="selected.config && Object.keys(selected.config).length">
            <h4>配置参数</h4>
            <div class="cfg-row" v-for="(v, k) in selected.config" :key="k">
              <span>{{ k }}</span>
              <code>{{ formatValue(v) }}</code>
            </div>
          </div>
          <div class="insp-section" v-if="selected.prompt">
            <h4>提示词</h4>
            <pre class="prompt">{{ selected.prompt }}</pre>
          </div>
          <div class="insp-section" v-if="selected.type === 'retrieval' || selected.id === 'health_answer'">
            <h4>向量库</h4>
            <div class="cfg-row" v-for="(v, k) in vectorDetail" :key="k">
              <span>{{ k }}</span><code>{{ v }}</code>
            </div>
          </div>
        </template>
        <div v-else class="empty">点击左侧任意节点查看提示词与配置</div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { get } from '../utils/request'

const NODE_W = 214
const NODE_H = 86
const COL_GAP = 238
const ROW_GAP = 132
const PAD_X = 36
const PAD_Y = 36

const nodes = ref([])
const edges = ref([])
const meta = ref({})
const selected = ref(null)
const zoom = ref(0.9)
const error = ref('')

const TYPE_LABEL = {
  start: '入口', end: '出口', router: '路由', agent: '处理器', retrieval: '检索',
  confirm: '交互确认', card: '卡片', llm: '模型回答', tool: '工具', action: '动作'
}
function typeLabel(t) { return TYPE_LABEL[t] || t }
function formatValue(v) {
  if (v == null) return ''
  if (typeof v === 'object') return JSON.stringify(v)
  return String(v)
}

const nodeMap = computed(() => {
  const map = {}
  for (const n of nodes.value) {
    map[n.id] = { x: PAD_X + (n.col - 1) * COL_GAP, y: PAD_Y + n.row * ROW_GAP }
  }
  return map
})
const canvasW = computed(() => {
  const maxCol = Math.max(1, ...nodes.value.map(n => n.col || 1))
  return PAD_X * 2 + maxCol * COL_GAP + NODE_W
})
const canvasH = computed(() => {
  const maxRow = Math.max(0, ...nodes.value.map(n => n.row || 0))
  return PAD_Y * 2 + (maxRow + 1) * ROW_GAP
})
const vectorSummary = computed(() => {
  const v = meta.value.vectorStore || {}
  return {
    '向量库': `${v.provider || '-'} · ${v.collection || '-'}`,
    'Embedding': `${v.embeddingModel || '-'} (${v.dimensions || '-'}维)`,
    'TopK / 阈值': `${v.topK ?? '-'} / ${v.similarityThreshold ?? '-'}`
  }
})
const vectorDetail = computed(() => meta.value.vectorStore || {})

function edgePath(e) {
  const s = nodeMap.value[e.source]
  const t = nodeMap.value[e.target]
  if (!s || !t) return ''
  const sx = s.x + NODE_W
  const sy = s.y + NODE_H / 2
  const tx = t.x
  const ty = t.y + NODE_H / 2
  const dx = Math.max(40, Math.abs(tx - sx) * 0.45)
  return `M ${sx} ${sy} C ${sx + dx} ${sy}, ${tx - dx} ${ty}, ${tx} ${ty}`
}

async function load() {
  try {
    const data = await get('/admin/agent/workflow/graph')
    nodes.value = data.nodes || []
    edges.value = data.edges || []
    meta.value = data.meta || {}
    selected.value = nodes.value.find(n => n.id === 'router') || nodes.value[0]
  } catch (e) {
    error.value = e.message || '加载工作流图失败'
  }
}
onMounted(load)
</script>

<style scoped>
.graph-page { height: 100vh; display: flex; flex-direction: column; background: #f5f7fb; overflow: hidden; }
.topbar { display: flex; justify-content: space-between; align-items: center; gap: 16px; padding: 16px 22px; background: #fff; border-bottom: 1px solid #eaecf0; flex-wrap: wrap; }
.topbar h2 { margin: 0; font-size: 18px; color: #101828; }
.sub { margin: 4px 0 0; font-size: 12px; color: #667085; }
.top-actions { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.vector-chip { display: flex; gap: 6px; align-items: center; padding: 6px 10px; border-radius: 8px; background: #f2f6ff; font-size: 12px; color: #475467; }
.vector-chip strong { color: #1d4ed8; font-weight: 600; }
.zoom-group { display: flex; align-items: center; gap: 6px; border: 1px solid #d0d5dd; border-radius: 8px; padding: 3px 6px; background: #fff; font-size: 12px; }
.zoom-group button { border: none; background: transparent; cursor: pointer; padding: 4px 6px; color: #344054; font-size: 14px; }
.zoom-group .reset { font-size: 12px; color: #1677ff; }
.workspace { flex: 1; display: flex; min-height: 0; }
.canvas-wrap { flex: 1; overflow: auto; position: relative; }
.canvas { position: relative; background-image: radial-gradient(#dfe5f0 1px, transparent 1px); background-size: 18px 18px; }
.zoom-layer { position: absolute; left: 0; top: 0; transform-origin: 0 0; }
.edges { position: absolute; left: 0; top: 0; pointer-events: none; }
.node { position: absolute; min-height: 78px; box-sizing: border-box; padding: 9px 11px; border-radius: 12px; background: #fff; border: 1px solid #e4e9f2; box-shadow: 0 2px 8px rgba(16, 24, 40, .06); cursor: pointer; transition: box-shadow .15s, border-color .15s; }
.node:hover { box-shadow: 0 4px 14px rgba(22, 119, 255, .14); border-color: #b2ccff; }
.node.selected { border-color: #1677ff; box-shadow: 0 0 0 2px rgba(22, 119, 255, .18); }
.node-head { display: flex; align-items: center; gap: 5px; margin-bottom: 4px; }
.node-dot { width: 7px; height: 7px; border-radius: 50%; background: #98a2b3; }
.node-type { font-size: 10px; color: #667085; }
.node-title { font-size: 13px; font-weight: 600; color: #101828; line-height: 1.35; }
.node-sub { margin-top: 3px; font-size: 10px; color: #98a2b3; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.node.start, .node.end { border-left: 4px solid #12b76a; }
.node.router { border-left: 4px solid #7a5af8; }
.node.agent { border-left: 4px solid #1677ff; }
.node.retrieval { border-left: 4px solid #06aed4; }
.node.confirm { border-left: 4px solid #f79009; }
.node.card { border-left: 4px solid #2e90fa; }
.node.llm { border-left: 4px solid #444ce7; }
.node.tool { border-left: 4px solid #9e77ed; }
.node.action { border-left: 4px solid #ef6820; }
.node.start .node-dot, .node.end .node-dot { background: #12b76a; }
.node.router .node-dot { background: #7a5af8; }
.node.agent .node-dot { background: #1677ff; }
.node.retrieval .node-dot { background: #06aed4; }
.node.confirm .node-dot { background: #f79009; }
.node.llm .node-dot { background: #444ce7; }
.node.tool .node-dot { background: #9e77ed; }
.node.action .node-dot { background: #ef6820; }
.inspector { width: 390px; background: #fff; border-left: 1px solid #eaecf0; overflow-y: auto; padding: 18px 18px 40px; box-sizing: border-box; }
.insp-head { border-radius: 14px; padding: 14px; background: linear-gradient(135deg, #f4f8ff, #fff); border: 1px solid #e6eefc; }
.insp-badge { display: inline-block; font-size: 11px; color: #1677ff; background: #eaf2ff; border-radius: 999px; padding: 3px 9px; }
.insp-head h3 { margin: 9px 0 4px; font-size: 17px; color: #101828; }
.insp-head p { margin: 0; font-size: 12px; color: #667085; }
.insp-section { margin-top: 18px; }
.insp-section h4 { margin: 0 0 8px; font-size: 13px; color: #344054; }
.desc { margin: 0; font-size: 13px; line-height: 1.7; color: #475467; }
.cfg-row { display: flex; justify-content: space-between; gap: 10px; padding: 7px 0; border-bottom: 1px dashed #eaecf0; font-size: 12px; }
.cfg-row span { color: #667085; flex-shrink: 0; }
.cfg-row code { color: #344054; text-align: right; word-break: break-all; }
.prompt { margin: 0; padding: 12px; border-radius: 10px; background: #0f172a; color: #e2e8f0; font-size: 12px; line-height: 1.65; white-space: pre-wrap; word-break: break-word; max-height: 360px; overflow-y: auto; font-family: Consolas, Monaco, monospace; }
.empty { color: #98a2b3; font-size: 13px; text-align: center; margin-top: 80px; }
.err { color: #d92d20; padding: 10px 22px; margin: 0; }
@media (max-width: 1100px) {
  .inspector { width: 320px; }
}
</style>
