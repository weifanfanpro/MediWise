<template>
  <div class="workflow-page">
    <header class="workflow-header">
      <div class="workflow-name">
        <span class="product-mark"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M5 7h5v5H5zM14 12h5v5h-5zM10 9h4v6M8 12v5h6"/></svg></span>
        <div><h2>依尼 AI 咨询</h2><p>可视化工作流编排</p></div>
        <span class="version-tag">V{{ meta.version || 0 }}</span>
        <span class="save-state" :class="{ dirty: isDirty }"><i />{{ isDirty ? '有未保存修改' : '所有更改已保存' }}</span>
      </div>
      <div class="header-actions">
        <button class="action-btn secondary" :disabled="!isDirty || saving" @click="discard">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor"><path d="M4 5v5h5M4.5 10a6 6 0 1 0 1-5"/></svg>撤销修改
        </button>
        <button class="action-btn secondary" :disabled="!isDirty || saving || publishing" @click="saveDraft">
          {{ saving ? '保存中…' : '保存草稿' }} <kbd>Ctrl S</kbd>
        </button>
        <button class="action-btn primary" :disabled="publishing || saving" @click="publish">
          <svg viewBox="0 0 20 20" fill="none" stroke="currentColor"><path d="M10 13V3m0 0L6 7m4-4 4 4M4 12v4h12v-4"/></svg>
          {{ publishing ? '发布中…' : '发布更新' }}
        </button>
      </div>
    </header>

    <div v-if="!meta.storageReady && !loading" class="storage-warning">配置存储表尚未初始化，请先执行 sql/init_ai_workflow_configs.sql；当前可浏览配置，保存和发布需要该表。</div>
    <div v-if="error" class="error-banner">{{ error }}<button @click="load">重新加载</button></div>

    <div class="workflow-body">
      <section class="canvas-section">
        <div class="canvas-toolbar">
          <nav class="scene-tabs" aria-label="业务分支">
            <button v-for="scene in scenes" :key="scene.id" :class="{ active: activeScene === scene.id }" @click="switchScene(scene.id)">
              <span v-html="scene.icon" />{{ scene.label }}
            </button>
          </nav>
          <div class="search-box">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor"><circle cx="8.5" cy="8.5" r="5.5"/><path d="m13 13 4 4"/></svg>
            <input v-model="search" placeholder="搜索当前流程" aria-label="搜索节点" />
            <kbd>⌘ K</kbd>
          </div>
        </div>
        <div class="flow-canvas">
          <VueFlow
            v-model:nodes="flowNodes"
            v-model:edges="flowEdges"
            :min-zoom="0.25"
            :max-zoom="1.6"
            :default-viewport="{ zoom: 0.75 }"
            fit-view-on-init
            :nodes-draggable="true"
            :nodes-connectable="false"
            :elements-selectable="true"
            @init="onFlowInit"
            @node-click="onNodeClick"
            @pane-click="selectedId = ''"
          >
            <Background :gap="20" :size="1" pattern-color="#cfdae4" />
            <Controls position="bottom-left" :show-interactive="false" />
            <MiniMap position="bottom-right" :pannable="true" :zoomable="true" node-color="#cbd9e5" mask-color="rgba(240,245,249,.76)" />
            <template #node-custom="nodeProps">
              <WorkflowNode v-bind="nodeProps" :data="decoratedData(nodeProps.data)" />
            </template>
            <Panel position="top-left" class="canvas-title"><strong>{{ currentScene.label }}</strong><span>{{ visibleCount }} 个节点</span></Panel>
            <Panel position="top-right" class="canvas-help">拖动空白处移动画布 · 滚轮缩放</Panel>
          </VueFlow>
          <div v-if="loading" class="loading-state"><span class="spinner" />正在加载工作流…</div>
        </div>
      </section>

      <aside v-if="selected" class="inspector">
        <template v-if="selected">
          <div class="inspector-header">
            <div><span class="eyebrow">节点配置</span><h3>{{ selected.title }}</h3><code>{{ selected.id }}</code></div>
            <button class="close-btn" aria-label="关闭配置" @click="selectedId = ''">×</button>
          </div>
          <div class="inspector-scroll">
            <div class="node-description">{{ selected.description }}</div>
            <section v-if="editableFields.length" class="config-section">
              <div class="section-title"><h4>运行参数</h4><span>发布后生效</span></div>
              <div v-for="field in editableFields" :key="field.key" class="field-group">
                <label :for="`field-${field.key}`">{{ field.label }}<small v-if="field.hint">{{ field.hint }}</small></label>
                <div v-if="field.type === 'number'" class="number-input">
                  <input :id="`field-${field.key}`" type="number" v-model.number="selected.config[field.key]" :min="field.min" :max="field.max" :step="field.step" />
                  <span v-if="field.unit">{{ field.unit }}</span>
                </div>
                <textarea v-else-if="field.type === 'textarea'" :id="`field-${field.key}`" v-model="selected.config[field.key]" rows="3" />
                <input v-else :id="`field-${field.key}`" v-model="selected.config[field.key]" type="text" />
              </div>
            </section>

            <section v-if="selected.prompt != null" class="config-section prompt-section">
              <div class="section-title"><h4>提示词</h4><span>{{ (selected.prompt || '').length }} 字符</span></div>
              <textarea v-model="selected.prompt" class="prompt-editor" rows="12" spellcheck="false" />
              <p class="field-help">提示词会作为该节点的系统指令。发布后对新对话立即生效。</p>
            </section>

            <section v-if="selected.config?.tools" class="config-section">
              <div class="section-title"><h4>已绑定工具</h4><span>{{ toolList.length }} 个</span></div>
              <div class="tool-list">
                <div v-for="tool in toolList" :key="tool"><span class="tool-symbol">ƒ</span><code>{{ tool }}</code><i>已连接</i></div>
              </div>
              <div class="mcp-setting"><span>MCP 服务</span><strong>{{ selected.config.mcp || '未接入' }}</strong></div>
            </section>

            <section v-if="readonlyEntries.length" class="config-section">
              <div class="section-title"><h4>执行信息</h4><span>系统定义</span></div>
              <dl class="readonly-list">
                <div v-for="item in readonlyEntries" :key="item.key"><dt>{{ fieldLabel(item.key) }}</dt><dd :title="formatValue(item.value)">{{ formatValue(item.value) }}</dd></div>
              </dl>
            </section>
          </div>
          <footer class="inspector-footer"><span><i :class="{ dirty: isDirty }" />{{ isDirty ? '修改仅保存在当前画布' : '当前节点已同步' }}</span><button :disabled="!isDirty" @click="publish">发布生效</button></footer>
        </template>
        <div v-else class="inspector-empty">
          <div class="empty-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor"><path d="M4 5h16v14H4zM9 5v14M12 9h5M12 13h5"/></svg></div>
          <h3>选择一个节点</h3><p>查看并修改提示词、模型参数、工具与知识库配置</p>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { VueFlow, Panel } from '@xyflow/vue'
import { Background } from '@xyflow/vue'
import { Controls } from '@xyflow/vue'
import { MiniMap } from '@xyflow/vue'
import WorkflowNode from '../components/WorkflowNode.vue'
import { get, post, put } from '../utils/request'
import { confirmDialog, toast } from '../utils/dialog'
import '@xyflow/vue/dist/style.css'

const sourceNodes = ref([])
const flowNodes = ref([])
const flowEdges = ref([])
const meta = ref({})
const selectedId = ref('router')
const original = ref('')
const search = ref('')
const loading = ref(true)
const saving = ref(false)
const publishing = ref(false)
const error = ref('')
const activeScene = ref('drug')
let flowInstance = null
const sceneNodeIds = {
  drug: ['start', 'router', 'drug_handler', 'drug_index', 'drug_qdrant', 'drug_confirm', 'drug_card', 'drug_answer', 'end'],
  health: ['start', 'router', 'health_handler', 'health_topic', 'health_clarify', 'health_answer', 'health_followup', 'end'],
  reminder: ['start', 'router', 'reminder_handler', 'reminder_agent', 'reminder_times', 'reminder_confirm', 'reminder_exec', 'reminder_delete', 'end'],
  chitchat: ['start', 'router', 'chitchat', 'end']
}
const sceneIcons = {
  all: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor"><rect x="3" y="3" width="5" height="5" rx="1"/><rect x="12" y="3" width="5" height="5" rx="1"/><rect x="3" y="12" width="5" height="5" rx="1"/><rect x="12" y="12" width="5" height="5" rx="1"/></svg>',
  drug: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor"><path d="m6 3 8 8a4 4 0 0 1-6 6l-5-5a4 4 0 0 1 6-6l8-2"/><path d="m6 14 7-7"/></svg>',
  health: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor"><path d="M10 17S3 13 3 8a4 4 0 0 1 7-2 4 4 0 0 1 7 2c0 5-7 9-7 9z"/></svg>',
  reminder: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor"><circle cx="10" cy="11" r="6"/><path d="M10 7v4l3 2M7 3h6"/></svg>',
  chitchat: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor"><path d="M16 10a6 6 0 0 1-6 6H5l-3 2 1-4a7 7 0 0 1-1-4 6 6 0 0 1 6-6h2a6 6 0 0 1 6 6z"/></svg>'
}
const scenes = [
  { id: 'all', label: '完整流程' }, { id: 'drug', label: '药品咨询' },
  { id: 'health', label: '健康知识' }, { id: 'reminder', label: '用药提醒' },
  { id: 'chitchat', label: '通用对话' }
].map(scene => ({ ...scene, icon: sceneIcons[scene.id] }))

const schemas = {
  router: [{ key: 'minConfidence', label: '最低置信度', type: 'number', min: 0, max: 1, step: .05, hint: '低于此值将触发二次识别' }, { key: 'fallbackPrompt', label: '低置信度引导语', type: 'textarea' }],
  drug_handler: [{ key: 'candidateCount', label: '候选药品数量', type: 'number', min: 1, max: 10, step: 1, unit: '个' }, { key: 'broadMatchScore', label: '语义召回最低分', type: 'number', min: 0, max: 1, step: .05 }, { key: 'noMatchOption', label: '无匹配选项文案' }],
  drug_qdrant: [{ key: 'topK', label: '召回数量 TopK', type: 'number', min: 1, max: 50, step: 1 }, { key: 'similarityThreshold', label: '相似度阈值', type: 'number', min: 0, max: 1, step: .05 }],
  drug_confirm: [{ key: 'confirmPrompt', label: '候选确认提示语', type: 'textarea' }, { key: 'quickQuestion', label: '补充说明', type: 'textarea' }],
  drug_answer: [{ key: 'drugNotFoundReply', label: '药品未收录兜底回复', type: 'textarea' }],
  health_handler: [{ key: 'topics', label: '健康主题选项', type: 'textarea', hint: '标签|值，逗号分隔' }, { key: 'durationOptions', label: '持续时间选项', type: 'textarea' }, { key: 'followupOptions', label: '追问选项', type: 'textarea' }, { key: 'invite', label: '首次进入邀请语', type: 'textarea' }],
  health_topic: [{ key: 'question', label: '主题选择问题', type: 'textarea' }],
  health_clarify: [{ key: 'question', label: '持续时间问题', type: 'textarea', hint: '支持 {topic} 变量' }, { key: 'options', label: '快捷选项', type: 'textarea' }],
  health_answer: [{ key: 'topK', label: '知识召回数量', type: 'number', min: 1, max: 50, step: 1 }],
  health_followup: [{ key: 'question', label: '回答后追问', type: 'textarea' }, { key: 'options', label: '快捷选项', type: 'textarea' }],
  reminder_handler: [{ key: 'confirmOption', label: '创建确认按钮' }, { key: 'deleteConfirmOption', label: '删除确认按钮' }]
}
const labelMap = { endpoint: '接口地址', persist: '持久化', model: '模型', timeoutMs: '超时时间', table: '数据表', statusFilter: '状态过滤', normalize: '归一化规则', collection: '知识库集合', embeddingModel: '向量模型', event: '事件类型', actions: '卡片动作', stream: '输出协议', agentModel: 'Agent 模型', options: '选项', api: '业务接口', autoAddMedicine: '自动加入药箱', messages: '消息表', interactions: '交互表', traces: '追踪表', vectorStore: '知识库' }

const selected = computed(() => sourceNodes.value.find(n => n.id === selectedId.value))
const isDirty = computed(() => original.value && JSON.stringify(payloadNodes()) !== original.value)
const editableFields = computed(() => (schemas[selected.value?.id] || []).filter(f => selected.value?.config?.[f.key] != null))
const readonlyEntries = computed(() => Object.entries(selected.value?.config || {}).filter(([key]) => !editableFields.value.some(f => f.key === key) && !['tools', 'mcp'].includes(key)).map(([key, value]) => ({ key, value })))
const toolList = computed(() => String(selected.value?.config?.tools || '').split('/').map(v => v.trim()).filter(Boolean))
const currentScene = computed(() => scenes.find(scene => scene.id === activeScene.value) || scenes[0])
const visibleCount = computed(() => activeScene.value === 'all' ? sourceNodes.value.length : sceneNodeIds[activeScene.value].length)

async function switchScene(id) {
  activeScene.value = id
  const allowed = sceneNodeIds[id]
  flowNodes.value = flowNodes.value.map(node => ({ ...node, hidden: allowed ? !allowed.includes(node.id) : false }))
  flowEdges.value = flowEdges.value.map(edge => ({ ...edge, hidden: allowed ? !allowed.includes(edge.source) || !allowed.includes(edge.target) : false }))
  if (allowed && !allowed.includes(selectedId.value)) selectedId.value = ''
  await nextTick()
  fitVisible()
}

function fitVisible() {
  const allowed = sceneNodeIds[activeScene.value]
  flowInstance?.fitView({ nodes: allowed || sourceNodes.value.map(node => node.id), padding: .18, duration: 280, maxZoom: .92 })
}

function onFlowInit(instance) {
  flowInstance = instance
  nextTick(fitVisible)
}

function decoratedData(data) {
  const query = search.value.trim().toLowerCase()
  const haystack = `${data.title} ${data.subtitle} ${data.description} ${data.prompt || ''} ${JSON.stringify(data.config || {})}`.toLowerCase()
  return { ...data, dirty: isDirty.value, dimmed: query && !haystack.includes(query) }
}
function fieldLabel(key) { return labelMap[key] || key }
function formatValue(value) { return value == null ? '-' : typeof value === 'object' ? JSON.stringify(value) : String(value) }
function positionOf(n) { return n.position || { x: 40 + ((n.col || 1) - 1) * 294, y: 40 + (n.row || 0) * 154 } }
function toFlowNode(n) {
  return { id: n.id, type: 'custom', position: positionOf(n), data: n, draggable: true }
}
function syncFlow() { flowNodes.value = sourceNodes.value.map(toFlowNode) }
function payloadNodes() {
  const positions = Object.fromEntries(flowNodes.value.map(n => [n.id, n.position]))
  return sourceNodes.value.map(n => ({ id: n.id, config: n.config || {}, prompt: n.prompt, position: positions[n.id] || positionOf(n) }))
}
function snapshot() { original.value = JSON.stringify(payloadNodes()) }
function onNodeClick({ node }) { selectedId.value = node.id }

async function load() {
  loading.value = true
  error.value = ''
  try {
    const data = await get('/admin/agent/workflow/graph')
    sourceNodes.value = data.nodes || []
    flowEdges.value = (data.edges || []).map((e, i) => ({ id: `edge-${i}`, source: e.source, target: e.target, label: e.label, type: 'smoothstep', animated: false, style: { stroke: '#9fb3c4', strokeWidth: 1.4 }, labelStyle: { fill: '#73899b', fontSize: 10, fontWeight: 500 }, labelBgStyle: { fill: '#f5f8fa', fillOpacity: .92 } }))
    meta.value = data.meta || {}
    selectedId.value = sourceNodes.value.some(n => n.id === 'router') ? 'router' : sourceNodes.value[0]?.id || ''
    syncFlow()
    await nextTick()
    snapshot()
    await switchScene(activeScene.value)
  } catch (e) {
    error.value = e.message || '加载工作流失败'
  } finally { loading.value = false }
}
async function saveDraft() {
  if (!isDirty.value) return
  saving.value = true
  try {
    await put('/admin/agent/workflow/draft', { nodes: payloadNodes() })
    snapshot()
    toast('草稿已保存，线上配置尚未变更', { tone: 'success' })
  } catch (e) { toast(e.message || '草稿保存失败', { tone: 'danger' }) }
  finally { saving.value = false }
}
async function publish() {
  const ok = await confirmDialog(`将当前 ${sourceNodes.value.length} 个节点的配置发布为 V${(meta.value.version || 0) + 1}？提示词、路由与检索参数会对新对话立即生效。`, { title: '发布工作流', confirmText: '确认发布', tone: 'info' })
  if (!ok) return
  publishing.value = true
  try {
    const result = await post('/admin/agent/workflow/publish', { nodes: payloadNodes() })
    meta.value.version = result.version
    snapshot()
    toast(`工作流 V${result.version} 已发布并生效`, { tone: 'success' })
  } catch (e) { toast(e.message || '发布失败', { tone: 'danger' }) }
  finally { publishing.value = false }
}
async function discard() {
  const ok = await confirmDialog('放弃当前画布中所有未发布修改，恢复已发布配置？', { title: '撤销草稿修改', confirmText: '放弃修改', tone: 'warn' })
  if (!ok) return
  try { await post('/admin/agent/workflow/draft/discard'); await load(); toast('已恢复已发布配置') }
  catch (e) { toast(e.message || '恢复失败', { tone: 'danger' }) }
}
function keyboard(e) {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') { e.preventDefault(); saveDraft() }
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); document.querySelector('.search-box input')?.focus() }
}
onMounted(() => { load(); window.addEventListener('keydown', keyboard) })
onBeforeUnmount(() => window.removeEventListener('keydown', keyboard))
</script>

<style scoped>
.workflow-page { height: calc(100vh - 60px); margin: -20px -28px -28px; display: flex; flex-direction: column; background: #f5f8fa; overflow: hidden; }
.workflow-header { min-height: 70px; padding: 12px 20px; display: flex; align-items: center; justify-content: space-between; gap: 16px; background: #fff; border-bottom: 1px solid #e2eaf0; z-index: 5; }
.workflow-name, .header-actions { display: flex; align-items: center; gap: 10px; }
.product-mark { width: 38px; height: 38px; display: grid; place-items: center; background: #eaf3fb; color: #2f7fd1; border-radius: 10px; }
.product-mark svg { width: 23px; }
.workflow-name h2 { font-size: 16px; margin: 0; }
.workflow-name p { margin: 2px 0 0; color: #8396a8; font-size: 11px; }
.version-tag { font-size: 10px; color: #4a6074; background: #f0f4f7; border: 1px solid #e1e8ed; padding: 2px 7px; border-radius: 5px; margin-left: 4px; }
.save-state { display: flex; align-items: center; gap: 6px; font-size: 11px; color: #8396a8; margin-left: 6px; }
.save-state i { width: 6px; height: 6px; border-radius: 50%; background: #1fa89a; }
.save-state.dirty { color: #a56d1c; }.save-state.dirty i { background: #d9922f; }
.action-btn { height: 36px; border: 1px solid #d8e2ea; border-radius: 7px; padding: 0 12px; display: flex; align-items: center; gap: 7px; font-size: 12px; font-weight: 600; transition: transform .12s, background .12s; }
.action-btn:hover:not(:disabled) { transform: translateY(-1px); }.action-btn:active:not(:disabled) { transform: translateY(1px); }
.action-btn:disabled { opacity: .45; cursor: not-allowed; }.action-btn svg { width: 15px; height: 15px; stroke-width: 1.7; }
.action-btn.secondary { background: #fff; color: #40586b; }.action-btn.secondary:hover:not(:disabled) { background: #f5f8fa; }
.action-btn.primary { color: #fff; background: #2675bd; border-color: #2675bd; box-shadow: 0 3px 8px rgba(38,117,189,.2); }.action-btn.primary:hover:not(:disabled) { background: #1b64a7; }
kbd { font: 9px inherit; color: #8b9aa7; border: 1px solid #dce4ea; border-radius: 3px; padding: 1px 4px; }
.storage-warning, .error-banner { padding: 8px 20px; font-size: 12px; color: #946219; background: #fff7e8; border-bottom: 1px solid #f2dfbd; }
.error-banner { color: #b53939; background: #fff1f0; display: flex; justify-content: space-between; }.error-banner button { border: 0; background: transparent; color: inherit; text-decoration: underline; }
.workflow-body { display: flex; flex: 1; min-height: 0; }
.canvas-section { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.canvas-toolbar { height: 54px; padding: 9px 16px; display: flex; justify-content: space-between; align-items: center; background: rgba(255,255,255,.82); border-bottom: 1px solid #e3eaf0; }
.search-box { display: flex; align-items: center; gap: 7px; width: 290px; height: 34px; border: 1px solid #dce5ec; border-radius: 7px; padding: 0 9px; background: #fff; }
.search-box:focus-within { border-color: #75a9d4; box-shadow: 0 0 0 2px rgba(47,127,209,.08); }.search-box svg { width: 15px; color: #8396a8; }.search-box input { min-width: 0; flex: 1; border: 0; outline: 0; font-size: 11px; color: #0f2438; }
.flow-legend { display: flex; gap: 16px; font-size: 10px; color: #8396a8; }.flow-legend span { display: flex; align-items: center; gap: 5px; }.flow-legend i { width: 6px; height: 6px; border-radius: 50%; }.flow-legend .live { background: #1fa89a; }.flow-legend .draft { background: #d9922f; }
.flow-canvas { flex: 1; min-height: 0; position: relative; }.flow-canvas :deep(.vue-flow) { background: #f5f8fa; }.flow-canvas :deep(.vue-flow__edge-textbg) { rx: 3; }.flow-canvas :deep(.vue-flow__controls) { border-radius: 8px; overflow: hidden; box-shadow: 0 3px 12px rgba(15,36,56,.1); }.flow-canvas :deep(.vue-flow__minimap) { border: 1px solid #dce5ec; border-radius: 8px; }
.canvas-count { margin: 12px; background: rgba(255,255,255,.9); border: 1px solid #e0e8ee; border-radius: 6px; padding: 5px 9px; color: #73899b; font-size: 10px; }
.loading-state { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; gap: 10px; background: rgba(245,248,250,.8); color: #667b8e; font-size: 13px; z-index: 10; }.spinner { width: 18px; height: 18px; border: 2px solid #cddce7; border-top-color: #2f7fd1; border-radius: 50%; animation: spin .8s linear infinite; }@keyframes spin { to { transform: rotate(360deg); } }
.inspector { width: 376px; flex: 0 0 376px; background: #fff; border-left: 1px solid #dfe7ed; display: flex; flex-direction: column; min-height: 0; transition: width .2s, flex-basis .2s; }.inspector.collapsed { width: 280px; flex-basis: 280px; }
.inspector-header { padding: 18px 18px 14px; border-bottom: 1px solid #e7edf1; display: flex; justify-content: space-between; }.eyebrow { color: #2f7fd1; font-size: 10px; font-weight: 700; text-transform: uppercase; letter-spacing: .08em; }.inspector-header h3 { margin: 4px 0; font-size: 17px; }.inspector-header code { color: #8a9caa; font-size: 10px; }.close-btn { border: 0; background: transparent; color: #8396a8; width: 30px; height: 30px; font-size: 23px; }
.inspector-scroll { flex: 1; min-height: 0; overflow-y: auto; padding: 16px 18px 24px; }.node-description { color: #667b8e; font-size: 12px; line-height: 1.7; padding: 11px 12px; border-radius: 8px; background: #f5f8fa; }
.config-section { padding: 19px 0; border-bottom: 1px solid #e9eff3; }.config-section:last-child { border-bottom: 0; }.section-title { display: flex; align-items: center; justify-content: space-between; margin-bottom: 14px; }.section-title h4 { margin: 0; font-size: 12px; }.section-title > span { font-size: 10px; color: #91a1ad; }
.field-group { margin-bottom: 14px; }.field-group:last-child { margin-bottom: 0; }.field-group label { display: flex; justify-content: space-between; align-items: center; font-size: 11px; font-weight: 600; color: #4a6074; margin-bottom: 6px; }.field-group small { font-size: 9px; font-weight: 400; color: #91a1ad; }.field-group input, .field-group textarea { width: 100%; border: 1px solid #d8e2e9; border-radius: 6px; padding: 8px 9px; outline: none; color: #243d50; background: #fff; font-size: 12px; line-height: 1.6; resize: vertical; }.field-group input:focus, .field-group textarea:focus, .prompt-editor:focus { border-color: #619dcc; box-shadow: 0 0 0 2px rgba(47,127,209,.08); }.number-input { position: relative; }.number-input input { padding-right: 40px; }.number-input span { position: absolute; right: 10px; top: 8px; font-size: 11px; color: #91a1ad; }
.prompt-editor { width: 100%; resize: vertical; min-height: 220px; border: 1px solid #d8e2e9; border-radius: 7px; background: #f8fafb; padding: 11px; color: #304b60; font: 11px/1.75 Consolas,'Microsoft YaHei',monospace; outline: 0; }.field-help { margin: 7px 0 0; color: #91a1ad; font-size: 10px; line-height: 1.5; }
.tool-list { display: flex; flex-direction: column; gap: 6px; }.tool-list > div { display: flex; align-items: center; gap: 8px; border: 1px solid #e3eaf0; border-radius: 6px; padding: 7px 8px; }.tool-symbol { display: grid; place-items: center; width: 20px; height: 20px; border-radius: 4px; background: #eef5fb; color: #2f7fd1; font: 12px Georgia; }.tool-list code { font-size: 10px; color: #40586b; overflow: hidden; text-overflow: ellipsis; }.tool-list i { font-style: normal; color: #1fa89a; font-size: 9px; margin-left: auto; }.mcp-setting { display: flex; justify-content: space-between; margin-top: 10px; font-size: 11px; color: #8396a8; }.mcp-setting strong { color: #4a6074; font-weight: 500; }
.readonly-list { margin: 0; }.readonly-list > div { display: grid; grid-template-columns: 86px 1fr; gap: 8px; padding: 7px 0; font-size: 11px; }.readonly-list dt { color: #8396a8; }.readonly-list dd { margin: 0; color: #40586b; text-align: right; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.inspector-footer { padding: 12px 18px; border-top: 1px solid #e3eaf0; display: flex; align-items: center; justify-content: space-between; }.inspector-footer > span { display: flex; align-items: center; gap: 5px; font-size: 9px; color: #8396a8; }.inspector-footer i { width: 5px; height: 5px; border-radius: 50%; background: #1fa89a; }.inspector-footer i.dirty { background: #d9922f; }.inspector-footer button { border: 0; background: transparent; color: #2f7fd1; font-size: 11px; font-weight: 600; }.inspector-footer button:disabled { color: #a7b4be; cursor: default; }
.inspector-empty { margin: auto; padding: 30px; text-align: center; }.empty-icon { width: 48px; height: 48px; display: grid; place-items: center; margin: 0 auto 14px; background: #eef5fb; border-radius: 12px; color: #6b96ba; }.empty-icon svg { width: 25px; }.inspector-empty h3 { font-size: 14px; margin: 0 0 6px; }.inspector-empty p { font-size: 11px; color: #8396a8; line-height: 1.7; margin: 0; }
@media (max-width: 1100px) { .save-state, .flow-legend, .action-btn kbd { display: none; }.inspector { width: 330px; flex-basis: 330px; }.workflow-header { padding: 10px 14px; }.action-btn { padding: 0 9px; } }
.workflow-page { --wf-ink: #172733; --wf-muted: #697c8b; --wf-line: #e1e7eb; --wf-accent: #246b9e; background: #f3f5f6; color: var(--wf-ink); }
.workflow-header { min-height: 64px; padding: 10px 20px; border-bottom-color: var(--wf-line); }
.product-mark { width: 34px; height: 34px; border-radius: 8px; background: #eaf1f5; color: var(--wf-accent); }
.workflow-name h2 { font-size: 15px; letter-spacing: 0; }.workflow-name p { color: var(--wf-muted); }
.version-tag { border: 0; background: #f0f3f5; color: var(--wf-muted); }
.action-btn { height: 34px; border-radius: 6px; border-color: #d5dde2; box-shadow: none; font-size: 12px; }
.action-btn.primary { background: var(--wf-accent); border-color: var(--wf-accent); box-shadow: none; }.action-btn.primary:hover:not(:disabled) { background: #1c597f; }
.canvas-toolbar { height: 58px; padding: 10px 16px; gap: 16px; background: #fff; border-bottom-color: var(--wf-line); }
.scene-tabs { display: flex; align-items: center; gap: 4px; padding: 3px; background: #f1f4f5; border-radius: 8px; }
.scene-tabs button { height: 32px; display: flex; align-items: center; gap: 6px; padding: 0 12px; border: 0; border-radius: 6px; background: transparent; color: var(--wf-muted); font-size: 12px; white-space: nowrap; transition: color .15s, background .15s, box-shadow .15s; }
.scene-tabs button:hover { color: var(--wf-ink); }.scene-tabs button.active { background: #fff; color: var(--wf-ink); font-weight: 600; box-shadow: 0 1px 3px rgba(23,39,51,.09); }
.scene-tabs button :deep(svg) { width: 15px; height: 15px; stroke-width: 1.5; }
.search-box { width: 218px; height: 34px; border-color: var(--wf-line); background: #f8f9fa; }.search-box input { font-size: 12px; background: transparent; }.search-box kbd { display: none; }
.flow-canvas :deep(.vue-flow) { background: #f4f6f7; }.flow-canvas :deep(.vue-flow__background) { opacity: .65; }
.flow-canvas :deep(.vue-flow__edge-path) { stroke: #b4c0c8 !important; stroke-width: 1.25px !important; }.flow-canvas :deep(.vue-flow__edge-text) { font-size: 11px !important; }.flow-canvas :deep(.vue-flow__edge-textbg) { fill: #f4f6f7 !important; }
.flow-canvas :deep(.vue-flow__controls) { border: 1px solid var(--wf-line); border-radius: 7px; box-shadow: 0 2px 8px rgba(23,39,51,.07); }.flow-canvas :deep(.vue-flow__controls-button) { width: 30px; height: 30px; border-bottom-color: var(--wf-line); fill: #405563; }
.flow-canvas :deep(.vue-flow__minimap) { width: 150px; height: 96px; background: #fff; border-color: var(--wf-line); box-shadow: 0 2px 8px rgba(23,39,51,.05); }
.canvas-title { margin: 16px; display: flex; align-items: baseline; gap: 8px; pointer-events: none; }.canvas-title strong { font-size: 14px; color: var(--wf-ink); }.canvas-title span { font-size: 12px; color: var(--wf-muted); }
.canvas-help { margin: 16px; color: #7a8b96; font-size: 12px; pointer-events: none; }
.inspector { width: 360px; flex-basis: 360px; border-left-color: var(--wf-line); box-shadow: -4px 0 18px rgba(23,39,51,.025); }
.inspector-header { padding: 20px; border-bottom-color: var(--wf-line); }.eyebrow { color: var(--wf-muted); letter-spacing: 0; text-transform: none; font-size: 12px; font-weight: 500; }.inspector-header h3 { font-size: 18px; margin: 5px 0; }.inspector-header code { font-size: 12px; color: #7c8d98; }
.inspector-scroll { padding: 20px; }.node-description { padding: 0 0 16px; background: transparent; color: var(--wf-muted); font-size: 13px; line-height: 1.7; border-bottom: 1px solid var(--wf-line); }
.config-section { padding: 20px 0; border-bottom-color: var(--wf-line); }.section-title { margin-bottom: 16px; }.section-title h4 { font-size: 13px; }.section-title > span { font-size: 12px; color: var(--wf-muted); }
.field-group { margin-bottom: 16px; }.field-group label { font-size: 13px; color: #405563; }.field-group small { font-size: 12px; color: var(--wf-muted); }
.field-group input, .field-group textarea, .prompt-editor { border-color: #d7dfe4; border-radius: 6px; background: #fff; color: var(--wf-ink); font-size: 13px; }.prompt-editor { background: #f7f8f9; line-height: 1.75; }.field-help { color: var(--wf-muted); font-size: 12px; }
.tool-list > div { border-color: var(--wf-line); padding: 9px; }.tool-list code, .mcp-setting, .readonly-list > div { font-size: 12px; }.inspector-footer { padding: 14px 20px; }.inspector-footer > span, .inspector-footer button { font-size: 12px; }
.inspector-empty h3 { font-size: 15px; }.inspector-empty p { font-size: 13px; }
@media (max-width: 1100px) { .save-state, .action-btn kbd, .canvas-help { display: none; }.inspector { width: 330px; flex-basis: 330px; }.workflow-header { padding: 10px 14px; }.action-btn { padding: 0 9px; }.scene-tabs button { padding: 0 9px; }.scene-tabs button :deep(svg) { display: none; }.search-box { width: 170px; } }
@media (max-width: 760px) { .workflow-page { margin: -20px -16px; height: calc(100vh - 60px); }.workflow-header { flex-wrap: wrap; }.workflow-name p, .version-tag, .action-btn.secondary:first-child { display: none; }.workflow-body { flex-direction: column; }.inspector { position: absolute; right: 0; top: 130px; bottom: 0; width: min(376px,90vw); z-index: 20; box-shadow: -8px 0 30px rgba(15,36,56,.12); }.canvas-toolbar { height: auto; flex-direction: column; align-items: stretch; padding: 8px; gap: 8px; }.scene-tabs { overflow-x: auto; }.scene-tabs button { min-height: 36px; }.search-box { width: 100%; }.canvas-help { display: none; } }
</style>
