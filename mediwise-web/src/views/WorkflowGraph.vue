<template>
  <div ref="wfPageRef" class="wf-page" :class="{ 'is-fullscreen': isFullscreen }">
    <!-- 顶部单一紧凑工具栏：分支切换 + 搜索 + 适配视图 + 全屏 -->
    <header class="wf-toolbar">
      <div class="wf-toolbar__left">
        <SegmentedControl
          :model-value="activeScene"
          :options="sceneOptions"
          aria-label="业务分支"
          @update:model-value="switchScene"
        />
        <span class="node-count">{{ visibleCount }} 节点 · {{ visibleEdgeCount }} 连线</span>
      </div>

      <div class="wf-toolbar__right">
        <div class="search-box">
          <svg class="search-box__icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <circle cx="9" cy="9" r="5.5" />
            <path d="M13.5 13.5L17 17" />
          </svg>
          <input
            ref="searchInputRef"
            v-model="search"
            type="text"
            placeholder="搜索节点名称 / ID / 参数…"
            aria-label="搜索节点"
            class="search-box__input"
          />
          <button
            v-if="search"
            type="button"
            class="search-box__clear"
            aria-label="清空搜索"
            @click="search = ''"
          >
            ×
          </button>
          <kbd v-else class="search-box__kbd">⌘K</kbd>
        </div>

        <button type="button" class="tool-btn" title="适配画布视角" @click="fitVisible">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" width="15" height="15" aria-hidden="true">
            <path d="M3.5 7.5V4.5a1 1 0 011-1h3M16.5 7.5V4.5a1 1 0 00-1-1h-3M3.5 12.5v3a1 1 0 001 1h3M16.5 12.5v3a1 1 0 01-1 1h-3" />
          </svg>
          适配画布
        </button>

        <button
          type="button"
          class="tool-btn"
          :class="{ active: isFullscreen }"
          :title="isFullscreen ? '退出全屏' : '全屏展示'"
          @click="toggleFullscreen"
        >
          <svg v-if="!isFullscreen" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" width="15" height="15" aria-hidden="true">
            <path d="M4 8V4h4M16 8V4h-4M4 12v4h4M16 12v4h-4" />
          </svg>
          <svg v-else viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" width="15" height="15" aria-hidden="true">
            <path d="M8 4v4H4M12 4v4h4M8 16v-4H4M12 16v-4h4" />
          </svg>
          {{ isFullscreen ? '退出全屏' : '全屏' }}
        </button>

        <span class="nacos-chip" title="运行配置来源">
          <i aria-hidden="true"></i>Nacos
        </span>
      </div>
    </header>

    <div v-if="error" class="error-banner" role="alert">
      <span>{{ error }}</span>
      <button type="button" @click="load">重新加载</button>
    </div>

    <!-- 主体：全视口画布 + 右侧滑入式节点详情抽屉 -->
    <div class="wf-stage">
      <div class="flow-canvas">
        <VueFlow
          v-model:nodes="flowNodes"
          :edges="decoratedEdges"
          :min-zoom="0.25"
          :max-zoom="1.6"
          :default-viewport="{ zoom: 0.78 }"
          fit-view-on-init
          :nodes-draggable="true"
          :nodes-connectable="false"
          :elements-selectable="true"
          @init="onFlowInit"
          @nodes-initialized="onNodesInitialized"
          @node-click="onNodeClick"
          @pane-click="selectedId = ''"
        >
          <Background :gap="22" :size="1" :pattern-color="isDark ? '#26374E' : '#d2dde8'" />
          <Controls position="bottom-left" :show-interactive="false" />
          <MiniMap
            position="bottom-right"
            :pannable="true"
            :zoomable="true"
            :node-color="miniMapNodeColor"
            :node-border-radius="4"
            :mask-color="isDark ? 'rgba(5, 12, 24, 0.45)' : 'rgba(11, 36, 71, 0.08)'"
          />
          <template #node-custom="nodeProps">
            <WorkflowNode v-bind="nodeProps" :data="decoratedData(nodeProps.data)" />
          </template>
        </VueFlow>

        <div class="track-legend" aria-label="双轨图例">
          <span class="legend-item"><i class="legend-dot legend-dot--mysql"></i>MySQL 药品轨道（纯结构化）</span>
          <span class="legend-item"><i class="legend-dot legend-dot--rag"></i>Qdrant 向量轨道（健康知识/非结构化文档，可选 RAG）</span>
        </div>

        <div v-if="loading" class="loading-state">
          <span class="spinner" aria-hidden="true"></span>
          <span>正在加载工作流…</span>
        </div>
      </div>

      <!-- 右侧结构化节点详情抽屉 -->
      <transition name="drawer">
        <aside v-if="selected" class="inspector" aria-label="节点详情">
          <header class="inspector__head">
            <div class="inspector__titles">
              <div class="inspector__badges">
                <span class="kind-pill">{{ nodeTypeLabel(selected.type) }}</span>
                <code class="id-pill">{{ selected.id }}</code>
              </div>
              <h3>{{ selected.title }}</h3>
            </div>
            <button type="button" class="close-btn" aria-label="关闭详情" @click="selectedId = ''">×</button>
          </header>

          <div class="inspector__body">
            <p v-if="selected.description" class="node-desc">{{ selected.description }}</p>

            <!-- 上下游链路导航 -->
            <section v-if="upstreamLinks.length || downstreamLinks.length" class="spec-block">
              <div class="spec-block__head">
                <h4>链路关系</h4>
                <span>{{ upstreamLinks.length }} 入 · {{ downstreamLinks.length }} 出</span>
              </div>

              <div v-if="upstreamLinks.length" class="link-group">
                <span class="link-group__label">上游输入</span>
                <div class="link-chips">
                  <button
                    v-for="link in upstreamLinks"
                    :key="`in-${link.nodeId}-${link.label}`"
                    type="button"
                    class="link-chip"
                    @click="focusNode(link.nodeId)"
                  >
                    <span class="link-chip__name">{{ link.title }}</span>
                    <span v-if="link.label" class="link-chip__cond">{{ link.label }}</span>
                  </button>
                </div>
              </div>

              <div v-if="downstreamLinks.length" class="link-group">
                <span class="link-group__label">下游去向</span>
                <div class="link-chips">
                  <button
                    v-for="link in downstreamLinks"
                    :key="`out-${link.nodeId}-${link.label}`"
                    type="button"
                    class="link-chip link-chip--out"
                    @click="focusNode(link.nodeId)"
                  >
                    <span class="link-chip__name">{{ link.title }}</span>
                    <span v-if="link.label" class="link-chip__cond">{{ link.label }}</span>
                  </button>
                </div>
              </div>
            </section>

            <!-- 运行参数（标准 Key-Value 格式） -->
            <section v-if="paramFields.length" class="spec-block">
              <div class="spec-block__head">
                <h4>运行参数</h4>
                <span>{{ paramFields.length }} 项</span>
              </div>
              <dl class="kv-table">
                <div v-for="field in paramFields" :key="field.key" class="kv-row">
                  <dt>
                    <span>{{ field.label }}</span>
                    <small v-if="field.hint">{{ field.hint }}</small>
                  </dt>
                  <dd>{{ formatValue(selected.config[field.key]) }}{{ field.unit ? ` ${field.unit}` : '' }}</dd>
                </div>
              </dl>
            </section>

            <!-- 提示词代码块（带一键复制） -->
            <section v-if="selected.prompt != null" class="spec-block">
              <div class="spec-block__head">
                <h4>Prompt</h4>
                <div class="spec-block__actions">
                  <span>{{ (selected.prompt || '').length }} 字符</span>
                  <button type="button" class="copy-btn" @click="copyPrompt(selected.prompt)">
                    {{ copied ? '已复制' : '复制' }}
                  </button>
                </div>
              </div>
              <pre class="prompt-code">{{ selected.prompt }}</pre>
            </section>

            <!-- 工具绑定 -->
            <section v-if="selected.config?.tools" class="spec-block">
              <div class="spec-block__head">
                <h4>绑定工具</h4>
                <span>{{ toolList.length }} 个</span>
              </div>
              <div class="tool-list">
                <div v-for="tool in toolList" :key="tool" class="tool-item">
                  <span class="tool-item__fn">fn</span>
                  <code>{{ tool }}</code>
                  <span class="tool-item__state">已绑定</span>
                </div>
              </div>
              <div class="mcp-row">
                <span>MCP 服务</span>
                <strong>{{ selected.config.mcp || '未接入' }}</strong>
              </div>
            </section>

            <!-- 执行元数据 -->
            <section v-if="readonlyEntries.length" class="spec-block">
              <div class="spec-block__head">
                <h4>执行属性</h4>
                <span>{{ readonlyEntries.length }} 项</span>
              </div>
              <dl class="kv-table">
                <div v-for="item in readonlyEntries" :key="item.key" class="kv-row">
                  <dt>{{ fieldLabel(item.key) }}</dt>
                  <dd :title="formatValue(item.value)">{{ formatValue(item.value) }}</dd>
                </div>
              </dl>
            </section>
          </div>
        </aside>
      </transition>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { VueFlow, Background, Controls, MiniMap, MarkerType } from '@xyflow/vue'
import WorkflowNode from '../components/WorkflowNode.vue'
import SegmentedControl from '../components/SegmentedControl.vue'
import { get } from '../utils/request'
import { useTheme } from '../composables/useTheme'
import '@xyflow/vue/dist/style.css'
import { ERROR_MESSAGES, toErrorMessage } from '../utils/errorMessage'

const { isDark } = useTheme()

const wfPageRef = ref(null)
const isFullscreen = ref(false)
const sourceNodes = ref([])
const rawEdges = ref([])
const flowNodes = ref([])
const selectedId = ref('')
const search = ref('')
const searchInputRef = ref(null)
const loading = ref(true)
const error = ref('')
const activeScene = ref('all')
const copied = ref(false)

let flowInstance = null
let nodesInitialized = false

const sceneNodeIds = {
  drug: ['start', 'router', 'drug_handler', 'drug_mysql', 'drug_confirm', 'drug_card', 'drug_answer', 'end'],
  health: ['start', 'router', 'health_handler', 'health_topic', 'health_clarify', 'health_rag', 'health_answer', 'health_followup', 'end'],
  reminder: ['start', 'router', 'reminder_handler', 'reminder_agent', 'reminder_times', 'reminder_confirm', 'reminder_exec', 'reminder_delete', 'end'],
  chitchat: ['start', 'router', 'chitchat', 'end']
}

const sceneOptions = [
  { value: 'all', label: '完整流程' },
  { value: 'drug', label: '药品咨询' },
  { value: 'health', label: '健康知识' },
  { value: 'reminder', label: '用药提醒' },
  { value: 'chitchat', label: '通用对话' }
]

const typeLabels = {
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

const schemas = {
  router: [
    { key: 'minConfidence', label: '最低置信度', hint: '低于此值触发二次识别' },
    { key: 'fallbackPrompt', label: '低置信度引导语' }
  ],
  drug_handler: [
    { key: 'dataSource', label: '数据来源' },
    { key: 'candidateCount', label: '候选药品数', unit: '个' },
    { key: 'vectorFallback', label: '向量库回退' },
    { key: 'noMatchOption', label: '无匹配选项文案' },
    { key: 'drugNotFoundReply', label: '未收录兜底回复' }
  ],
  drug_mysql: [
    { key: 'table', label: '业务数据表' },
    { key: 'indexTable', label: '名称索引表' },
    { key: 'statusFilter', label: '状态过滤规则' },
    { key: 'fallbackQuery', label: '索引未命中回退' },
    { key: 'missStrategy', label: '查无此药策略' }
  ],
  drug_confirm: [
    { key: 'confirmPrompt', label: '候选确认提示语' },
    { key: 'quickQuestion', label: '补充说明' }
  ],
  health_handler: [
    { key: 'ragSwitch', label: 'RAG 开关状态' },
    { key: 'topics', label: '健康主题选项', hint: '标签|值，逗号分隔' },
    { key: 'durationOptions', label: '持续时间选项' },
    { key: 'followupOptions', label: '追问选项' },
    { key: 'invite', label: '首次进入邀请语' }
  ],
  health_topic: [{ key: 'question', label: '主题选择问题' }],
  health_clarify: [
    { key: 'question', label: '持续时间问题', hint: '支持 {topic} 变量' },
    { key: 'options', label: '快捷选项' }
  ],
  health_rag: [
    { key: 'enabled', label: 'RAG 已启用' },
    { key: 'collection', label: '知识库集合' },
    { key: 'topK', label: '召回数量 TopK' },
    { key: 'similarityThreshold', label: '相似度阈值' },
    { key: 'kbScope', label: '服务范围' },
    { key: 'emptyFallback', label: '未命中回退' }
  ],
  health_followup: [
    { key: 'question', label: '回答后追问' },
    { key: 'options', label: '快捷选项' }
  ],
  reminder_handler: [
    { key: 'confirmOption', label: '创建确认按钮' },
    { key: 'deleteConfirmOption', label: '删除确认按钮' }
  ]
}

const labelMap = {
  endpoint: '接口地址',
  persist: '持久化',
  model: '模型',
  timeoutMs: '超时时间',
  table: '数据表',
  statusFilter: '状态过滤',
  collection: '知识库集合',
  embeddingModel: '向量模型',
  event: '事件类型',
  actions: '卡片动作',
  stream: '输出协议',
  agentModel: 'Agent 模型',
  options: '选项',
  confirmPrompt: '确认提示语',
  api: '业务接口',
  autoAddMedicine: '自动加入药箱',
  messages: '消息表',
  interactions: '交互表',
  traces: '追踪表',
  skipVectorRag: '跳过主链路向量 RAG',
  fallbackRag: '向量增强策略'
}

const nodeMap = computed(() => {
  const m = new Map()
  for (const n of sourceNodes.value) m.set(n.id, n)
  return m
})

const selected = computed(() => nodeMap.value.get(selectedId.value) || null)

const visibleNodeSet = computed(() => {
  const allowed = sceneNodeIds[activeScene.value]
  return new Set(allowed || sourceNodes.value.map(n => n.id))
})

const visibleCount = computed(() => visibleNodeSet.value.size)

// 反向 BFS 追踪选中节点的全部上游祖先节点与前置边，以及直接下游节点与出边
const traceState = computed(() => {
  const upstreamNodes = new Set()
  const upstreamEdgeIdx = new Set()
  const downstreamNodes = new Set()
  const downstreamEdgeIdx = new Set()
  const sid = selectedId.value
  const visible = visibleNodeSet.value
  if (!sid || !visible.has(sid)) {
    return { upstreamNodes, upstreamEdgeIdx, downstreamNodes, downstreamEdgeIdx }
  }

  // 直接下游
  rawEdges.value.forEach((e, idx) => {
    if (!visible.has(e.source) || !visible.has(e.target)) return
    if (e.source === sid) {
      downstreamNodes.add(e.target)
      downstreamEdgeIdx.add(idx)
    }
  })

  // 反向 BFS 追踪全部上游前置链路
  const queue = [sid]
  const visited = new Set([sid])
  while (queue.length) {
    const cur = queue.shift()
    rawEdges.value.forEach((e, idx) => {
      if (!visible.has(e.source) || !visible.has(e.target)) return
      if (e.target === cur) {
        upstreamEdgeIdx.add(idx)
        upstreamNodes.add(e.source)
        if (!visited.has(e.source)) {
          visited.add(e.source)
          queue.push(e.source)
        }
      }
    })
  }

  return { upstreamNodes, upstreamEdgeIdx, downstreamNodes, downstreamEdgeIdx }
})

const relatedNodeIds = computed(() => {
  const set = new Set()
  for (const id of traceState.value.upstreamNodes) set.add(id)
  for (const id of traceState.value.downstreamNodes) set.add(id)
  return set
})

// 动态装饰连线：全部带方向箭头；选中节点时高亮完整上游前置链路（品牌蓝流动）与直接下游（薄荷绿）
const decoratedEdges = computed(() => {
  const sid = selectedId.value
  const visible = visibleNodeSet.value
  const dark = isDark.value
  const { upstreamEdgeIdx, downstreamEdgeIdx } = traceState.value
  return rawEdges.value.map((e, i) => {
    const hidden = !visible.has(e.source) || !visible.has(e.target)
    const isUpstream = upstreamEdgeIdx.has(i)
    const isDownstream = downstreamEdgeIdx.has(i)
    const isHighlighted = isUpstream || isDownstream
    const isDimmed = !!sid && !isHighlighted
    const stroke = isUpstream
      ? (dark ? '#4DA3FF' : '#1482F5')
      : isDownstream
        ? (dark ? '#2BC4A5' : '#17B897')
        : (dark ? '#5A7492' : '#a9bdd0')
    const labelFill = isUpstream
      ? (dark ? '#7CC0FF' : '#0E66C8')
      : isDownstream
        ? (dark ? '#4AD9BC' : '#0f8a70')
        : (dark ? '#A5B7CC' : '#5e748a')
    const labelBg = isUpstream
      ? (dark ? '#162C48' : '#ebf4ff')
      : isDownstream
        ? (dark ? '#12312D' : '#e9faf5')
        : (dark ? '#1A283B' : '#f5f8fc')

    return {
      id: `edge-${i}`,
      source: e.source,
      target: e.target,
      label: e.label,
      type: 'smoothstep',
      hidden,
      animated: isUpstream,
      markerEnd: {
        type: MarkerType.ArrowClosed,
        width: 16,
        height: 16,
        color: stroke
      },
      style: {
        stroke,
        strokeWidth: isHighlighted ? 2.2 : 1.4,
        opacity: isDimmed ? (dark ? 0.35 : 0.25) : 1
      },
      labelStyle: {
        fill: labelFill,
        fontSize: 11,
        fontWeight: isHighlighted ? 600 : 500
      },
      labelBgStyle: {
        fill: labelBg,
        fillOpacity: 0.96
      },
      labelBgPadding: [6, 3],
      labelBgBorderRadius: 4
    }
  })
})

function miniMapNodeColor(node) {
  if (node.id === selectedId.value) return '#1482F5'
  if (traceState.value.upstreamNodes.has(node.id)) return isDark.value ? '#5DABFF' : '#7ab6f7'
  if (traceState.value.downstreamNodes.has(node.id)) return '#17B897'
  const t = node.data?.type
  if (t === 'start' || t === 'end') return isDark.value ? '#8FA9C9' : '#0B2447'
  if (t === 'db') return '#3b8bf5'
  if (t === 'retrieval') return '#66d1ba'
  if (t === 'confirm' || t === 'card') return '#e6ae5c'
  return isDark.value ? '#4B627E' : '#bfd2e4'
}

const visibleEdgeCount = computed(() => decoratedEdges.value.filter(e => !e.hidden).length)

const upstreamLinks = computed(() => {
  if (!selectedId.value) return []
  const visible = visibleNodeSet.value
  return rawEdges.value
    .filter(e => e.target === selectedId.value && visible.has(e.source))
    .map(e => ({
      nodeId: e.source,
      title: nodeMap.value.get(e.source)?.title || e.source,
      label: e.label || ''
    }))
})

const downstreamLinks = computed(() => {
  if (!selectedId.value) return []
  const visible = visibleNodeSet.value
  return rawEdges.value
    .filter(e => e.source === selectedId.value && visible.has(e.target))
    .map(e => ({
      nodeId: e.target,
      title: nodeMap.value.get(e.target)?.title || e.target,
      label: e.label || ''
    }))
})

const paramFields = computed(() =>
  (schemas[selected.value?.id] || []).filter(f => selected.value?.config?.[f.key] != null)
)

const readonlyEntries = computed(() =>
  Object.entries(selected.value?.config || {})
    .filter(([key]) => !paramFields.value.some(f => f.key === key) && !['tools', 'mcp'].includes(key))
    .map(([key, value]) => ({ key, value }))
)

const toolList = computed(() =>
  String(selected.value?.config?.tools || '')
    .split('/')
    .map(v => v.trim())
    .filter(Boolean)
)

function nodeTypeLabel(type) {
  return typeLabels[type] || type || '节点'
}

function fieldLabel(key) {
  return labelMap[key] || key
}

function formatValue(value) {
  if (value == null) return '-'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}

function positionOf(n) {
  return n.position || { x: 40 + ((n.col || 1) - 1) * 300, y: 40 + (n.row || 0) * 156 }
}

function toFlowNode(n) {
  return { id: n.id, type: 'custom', position: positionOf(n), data: n, draggable: true }
}

function decoratedData(data) {
  const query = search.value.trim().toLowerCase()
  const haystack = `${data.id} ${data.title} ${data.subtitle} ${data.description} ${data.prompt || ''} ${JSON.stringify(data.config || {})}`.toLowerCase()
  const searchDimmed = !!query && !haystack.includes(query)
  const related = relatedNodeIds.value.has(data.id)
  return {
    ...data,
    related,
    dimmed: searchDimmed
  }
}

async function switchScene(id) {
  activeScene.value = id
  const allowed = sceneNodeIds[id]
  flowNodes.value = flowNodes.value.map(node => {
    const hidden = allowed ? !allowed.includes(node.id) : false
    return node.hidden === hidden ? node : { ...node, hidden }
  })
  if (allowed && selectedId.value && !allowed.includes(selectedId.value)) {
    selectedId.value = ''
  }
  await nextTick()
  flowInstance?.updateNodeInternals?.(allowed || sourceNodes.value.map(node => node.id))
  fitVisible()
}

function fitVisible() {
  const allowed = sceneNodeIds[activeScene.value]
  const ids = allowed || sourceNodes.value.map(node => node.id)
  flowInstance?.fitView({
    nodes: ids.map(id => ({ id })),
    padding: 0.16,
    duration: 280,
    maxZoom: 0.95
  })
}

function focusNode(nodeId) {
  selectedId.value = nodeId
  const target = flowNodes.value.find(n => n.id === nodeId)
  if (target && flowInstance?.setCenter) {
    flowInstance.setCenter(target.position.x + 122, target.position.y + 52, {
      zoom: Math.max(flowInstance.getViewport?.().zoom || 0.8, 0.82),
      duration: 260
    })
  }
}

function onFlowInit(instance) {
  flowInstance = instance
  nextTick(fitVisible)
}

function onNodesInitialized() {
  // 先让全部节点完成尺寸测量，再按场景隐藏，避免未展示节点一直 visibility:hidden
  nodesInitialized = true
  switchScene(activeScene.value)
}

function onNodeClick({ node }) {
  selectedId.value = node.id
}

async function copyPrompt(text) {
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    copied.value = true
    window.setTimeout(() => {
      copied.value = false
    }, 1600)
  } catch {
    // 剪贴板不可用时静默忽略
  }
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const data = await get('/admin/agent/workflow/graph')
    sourceNodes.value = data.nodes || []
    rawEdges.value = data.edges || []
    selectedId.value = ''
    nodesInitialized = false
    flowNodes.value = sourceNodes.value.map(toFlowNode)
    await nextTick()
    if (nodesInitialized) await switchScene(activeScene.value)
  } catch (e) {
    error.value = toErrorMessage(e, ERROR_MESSAGES.WORKFLOW_LOAD_FAILED)
  } finally {
    loading.value = false
  }
}

async function toggleFullscreen() {
  const el = wfPageRef.value
  if (!el) return
  try {
    if (!document.fullscreenElement) {
      await el.requestFullscreen()
    } else {
      await document.exitFullscreen()
    }
  } catch {
    // 浏览器不支持或被拦截时静默处理
  }
}

function onFullscreenChange() {
  isFullscreen.value = document.fullscreenElement === wfPageRef.value
  window.setTimeout(fitVisible, 120)
}

function keyboard(e) {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault()
    searchInputRef.value?.focus()
  } else if (e.key === 'Escape' && selectedId.value && !document.fullscreenElement) {
    selectedId.value = ''
  }
}

onMounted(() => {
  load()
  window.addEventListener('keydown', keyboard)
  document.addEventListener('fullscreenchange', onFullscreenChange)
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', keyboard)
  document.removeEventListener('fullscreenchange', onFullscreenChange)
})
</script>

<style scoped>
/* 抵消 .app-content 的内边距，让工作流画布铺满主工作区 */
.wf-page {
  height: calc(100vh - 64px);
  margin: -24px -28px -32px;
  display: flex;
  flex-direction: column;
  background: var(--bg-root);
  overflow: hidden;
}

.wf-page.is-fullscreen {
  height: 100vh;
  margin: 0;
}

/* ─── 单一紧凑工具栏 ─── */
.wf-toolbar {
  height: 56px;
  padding: 0 20px;
  background: var(--bg-card);
  border-bottom: 1px solid var(--border-light);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-shrink: 0;
  z-index: 10;
}

.wf-toolbar__left,
.wf-toolbar__right {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.node-count {
  font-size: 0.78rem;
  color: var(--text-tertiary);
  white-space: nowrap;
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
  width: 248px;
}

.search-box__icon {
  position: absolute;
  left: 10px;
  width: 15px;
  height: 15px;
  color: var(--text-tertiary);
  pointer-events: none;
}

.search-box__input {
  width: 100%;
  height: 34px;
  padding: 0 38px 0 32px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  background: var(--bg-root);
  color: var(--text-heading);
  font-size: 0.82rem;
  outline: none;
  transition: background var(--duration-fast), border-color var(--duration-fast), box-shadow var(--duration-fast);
}

.search-box__input:focus {
  background: var(--bg-card);
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-glow);
}

.search-box__clear {
  position: absolute;
  right: 6px;
  width: 20px;
  height: 20px;
  border: none;
  border-radius: 50%;
  background: transparent;
  color: var(--text-tertiary);
  font-size: 0.95rem;
  line-height: 1;
  display: grid;
  place-items: center;
}

.search-box__clear:hover {
  background: var(--bg-muted);
  color: var(--text-heading);
}

.search-box__kbd {
  position: absolute;
  right: 8px;
  padding: 1px 5px;
  border: 1px solid var(--border);
  border-radius: 4px;
  background: var(--bg-card);
  color: var(--text-tertiary);
  font-family: 'Outfit', sans-serif;
  font-size: 0.68rem;
  pointer-events: none;
}

.tool-btn {
  height: 34px;
  padding: 0 11px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.8rem;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
  transition: background var(--duration-fast), border-color var(--duration-fast), color var(--duration-fast);
}

.tool-btn:hover,
.tool-btn.active {
  background: var(--primary-ghost);
  border-color: var(--primary);
  color: var(--primary-dark);
}

.nacos-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 10px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-full);
  background: var(--bg-root);
  color: var(--text-secondary);
  font-family: 'Outfit', sans-serif;
  font-size: 0.74rem;
  font-weight: 600;
}

.nacos-chip i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--accent);
}

.error-banner {
  padding: 9px 20px;
  background: rgba(217, 62, 62, 0.08);
  border-bottom: 1px solid rgba(217, 62, 62, 0.2);
  color: var(--text-red);
  font-size: 0.84rem;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.error-banner button {
  border: none;
  background: transparent;
  color: inherit;
  font-weight: 600;
  text-decoration: underline;
}

/* ─── 画布主舞台 ─── */
.wf-stage {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  overflow: hidden;
}

.flow-canvas {
  position: relative;
  flex: 1;
  min-width: 0;
  height: 100%;
}

.track-legend {
  position: absolute;
  bottom: 18px;
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 7px 14px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-full);
  background: var(--bg-card);
  box-shadow: var(--shadow-sm);
  font-size: 0.76rem;
  color: var(--text-secondary);
  white-space: nowrap;
  z-index: 5;
  pointer-events: none;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.legend-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.legend-dot--mysql {
  background: #3b8bf5;
}

.legend-dot--rag {
  background: var(--accent);
}

@media (max-width: 1180px) {
  .track-legend {
    display: none;
  }
}

.flow-canvas :deep(.vue-flow) {
  background: var(--bg-root);
  --xy-background-color: var(--bg-root);
}

.flow-canvas :deep(.vue-flow__background) {
  background-color: var(--bg-root);
}

.flow-canvas :deep(.vue-flow__controls) {
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-md);
  overflow: hidden;
}

.flow-canvas :deep(.vue-flow__controls-button) {
  width: 30px;
  height: 30px;
  background: var(--bg-card);
  border-bottom-color: var(--border-light);
  fill: var(--text-secondary);
}

.flow-canvas :deep(.vue-flow__controls-button:hover) {
  background: var(--bg-muted);
  fill: var(--text-heading);
}

.flow-canvas :deep(.vue-flow__attribution) {
  background: transparent;
}

.flow-canvas :deep(.vue-flow__minimap) {
  width: 196px;
  height: 124px;
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  background: var(--bg-card);
  box-shadow: var(--shadow-lg);
  overflow: hidden;
}

.loading-state {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  background: var(--bg-loading-mask);
  color: var(--text-secondary);
  font-size: 0.88rem;
  z-index: 10;
}

.spinner {
  width: 18px;
  height: 18px;
  border: 2px solid var(--border);
  border-top-color: var(--primary);
  border-radius: 50%;
  animation: spin 0.75s linear infinite;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

/* ─── 右侧结构化详情抽屉 ─── */
.inspector {
  position: absolute;
  top: 12px;
  right: 12px;
  bottom: 12px;
  width: 388px;
  max-width: calc(100vw - 24px);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-xl);
  background: var(--bg-card);
  box-shadow: var(--shadow-xl);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  z-index: 20;
}

.drawer-enter-active {
  transition: transform 240ms cubic-bezier(0.22, 1, 0.36, 1), opacity 180ms var(--ease-out);
}
.drawer-leave-active {
  transition: transform 180ms var(--ease-out), opacity 140ms var(--ease-out);
}
.drawer-enter-from,
.drawer-leave-to {
  transform: translateX(20px);
  opacity: 0;
}

.inspector__head {
  padding: 18px 20px 14px;
  border-bottom: 1px solid var(--border-light);
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.inspector__titles {
  min-width: 0;
}

.inspector__badges {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.kind-pill {
  padding: 2px 8px;
  border-radius: 5px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  font-size: 0.72rem;
  font-weight: 600;
}

.id-pill {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.74rem;
  color: var(--text-tertiary);
}

.inspector__head h3 {
  margin: 0;
  font-size: 1.05rem;
  font-weight: 700;
  color: var(--text-heading);
}

.close-btn {
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 7px;
  background: transparent;
  color: var(--text-tertiary);
  font-size: 1.25rem;
  line-height: 1;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.close-btn:hover {
  background: var(--bg-muted);
  color: var(--text-heading);
}

.inspector__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 16px 20px 24px;
}

.node-desc {
  margin: 0 0 16px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: var(--bg-root);
  color: var(--text-secondary);
  font-size: 0.83rem;
  line-height: 1.6;
}

.spec-block {
  padding: 16px 0;
  border-top: 1px solid var(--border-light);
}

.spec-block:first-child {
  padding-top: 0;
  border-top: none;
}

.spec-block__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.spec-block__head h4 {
  margin: 0;
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--text-heading);
}

.spec-block__head > span,
.spec-block__actions span {
  font-size: 0.74rem;
  color: var(--text-tertiary);
}

.spec-block__actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.copy-btn {
  height: 24px;
  padding: 0 8px;
  border: 1px solid var(--border);
  border-radius: 5px;
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.72rem;
  font-weight: 500;
}

.copy-btn:hover {
  border-color: var(--primary);
  color: var(--primary-dark);
}

/* 上下游链路芯片 */
.link-group {
  margin-bottom: 10px;
}

.link-group:last-child {
  margin-bottom: 0;
}

.link-group__label {
  display: block;
  margin-bottom: 6px;
  font-size: 0.74rem;
  color: var(--text-tertiary);
}

.link-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.link-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border: 1px solid var(--border);
  border-radius: 7px;
  background: var(--bg-card);
  color: var(--text-heading);
  font-size: 0.78rem;
  font-weight: 500;
  transition: border-color var(--duration-fast), background var(--duration-fast);
}

.link-chip:hover {
  border-color: var(--primary);
  background: var(--primary-ghost);
  color: var(--primary-dark);
}

.link-chip--out {
  border-color: rgba(20, 130, 245, 0.24);
}

.link-chip__cond {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--bg-muted);
  color: var(--text-tertiary);
  font-size: 0.7rem;
}

/* 标准 Key-Value 表格 */
.kv-table {
  margin: 0;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  overflow: hidden;
}

.kv-row {
  display: grid;
  grid-template-columns: 112px minmax(0, 1fr);
  gap: 10px;
  padding: 8px 11px;
  border-bottom: 1px solid var(--border-light);
  font-size: 0.8rem;
}

.kv-row:last-child {
  border-bottom: none;
}

.kv-row dt {
  color: var(--text-tertiary);
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.kv-row dt small {
  font-size: 0.7rem;
  color: #93a6b8;
}

.kv-row dd {
  margin: 0;
  color: var(--text-heading);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.78rem;
  line-height: 1.5;
  word-break: break-word;
  text-align: right;
}

.prompt-code {
  margin: 0;
  max-height: 260px;
  overflow-y: auto;
  padding: 12px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  background: var(--bg-root);
  color: var(--text-heading);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, 'Microsoft YaHei', monospace;
  font-size: 0.76rem;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.tool-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.tool-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  background: var(--bg-card);
}

.tool-item__fn {
  width: 20px;
  height: 20px;
  border-radius: 5px;
  background: var(--primary-ghost);
  color: var(--primary-dark);
  font-family: ui-monospace, monospace;
  font-size: 0.7rem;
  font-weight: 700;
  display: grid;
  place-items: center;
}

.tool-item code {
  font-size: 0.78rem;
  color: var(--text-heading);
  overflow: hidden;
  text-overflow: ellipsis;
}

.tool-item__state {
  margin-left: auto;
  font-size: 0.72rem;
  color: var(--text-mint);
  font-weight: 500;
}

.mcp-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--border-light);
  font-size: 0.8rem;
  color: var(--text-tertiary);
}

.mcp-row strong {
  color: var(--text-heading);
  font-weight: 600;
}

@media (max-width: 1100px) {
  .node-count,
  .nacos-chip {
    display: none;
  }
  .search-box {
    width: 190px;
  }
}

@media (max-width: 760px) {
  .wf-toolbar {
    height: auto;
    padding: 10px 12px;
    flex-direction: column;
    align-items: stretch;
    gap: 10px;
  }
  .wf-toolbar__left,
  .wf-toolbar__right {
    justify-content: space-between;
  }
  .search-box {
    flex: 1;
    width: auto;
  }
}
</style>
