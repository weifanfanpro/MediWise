<template>
  <div class="page-shell dashboard">
    <!-- 顶部 4 列动效 KPI 卡片 -->
    <section class="kpi-grid" aria-label="核心运营指标">
      <article v-for="(stat, i) in kpiCards" :key="stat.key" class="kpi-card">
        <div class="kpi-card__head">
          <span class="kpi-dot" :class="`kpi-dot--${stat.tone}`" aria-hidden="true"></span>
          <span class="kpi-label">{{ stat.label }}</span>
          <span class="kpi-tag">{{ stat.tag }}</span>
        </div>
        <div class="kpi-card__body">
          <span class="kpi-value">{{ animatedValues[i] }}</span>
          <svg class="kpi-spark" viewBox="0 0 72 28" fill="none" aria-hidden="true">
            <path
              :d="stat.sparkPath"
              :stroke="stat.stroke"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </div>
        <p class="kpi-sub">{{ stat.sub }}</p>
      </article>
    </section>

    <!-- 核心可视化主舞台：左 3D WebGL 立体柱状图 + 右 订单履约动态环形图 -->
    <section class="viz-grid">
      <article class="viz-card viz-card--3d">
        <header class="viz-card__head">
          <div>
            <h2>药品库 3D 立体分布</h2>
            <p>按药品分类 × 知识库入库状态实时渲染 · 支持拖拽旋转与滚轮缩放</p>
          </div>
          <div class="viz-controls">
            <span class="legend-item"><i class="lg-mint"></i>已进知识库</span>
            <span class="legend-item"><i class="lg-blue"></i>待进知识库</span>
            <button
              type="button"
              class="rotate-btn"
              :class="{ active: autoRotate }"
              @click="toggleAutoRotate"
            >
              {{ autoRotate ? '暂停旋转' : '自动旋转' }}
            </button>
          </div>
        </header>
        <div ref="chart3dRef" class="chart-3d-box"></div>
      </article>

      <article class="viz-card viz-card--donut">
        <header class="viz-card__head">
          <div>
            <h2>订单履约分布</h2>
            <p>积分商城订单 5 态流转实时占比</p>
          </div>
          <span class="live-pill"><i aria-hidden="true"></i>实时</span>
        </header>
        <div ref="orderDonutRef" class="chart-donut-box"></div>
        <div class="donut-stats">
          <div class="donut-stat">
            <span>全平台流通积分</span>
            <strong>{{ totalPoints.toLocaleString() }}</strong>
          </div>
          <div class="donut-stat">
            <span>商品低库存预警</span>
            <strong :class="{ warn: lowStockCount > 0 }">{{ lowStockCount }} 件</strong>
          </div>
        </div>
      </article>
    </section>

    <!-- 底部双栏：左 知识库与运营摘要（紧凑仪表） + 右 药品库分类分布 -->
    <section class="bottom-grid">
      <article class="viz-card coverage-card">
        <header class="viz-card__head">
          <div>
            <h2>知识库同步与台账摘要</h2>
            <p>标准药品库入库覆盖率与核心台账口径</p>
          </div>
        </header>

        <div class="coverage-body">
          <div class="ring-wrap" aria-label="知识库覆盖率">
            <svg viewBox="0 0 120 120" class="ring-svg">
              <circle cx="60" cy="60" r="48" fill="none" stroke="#E8EFF6" style="stroke: var(--border-light)" stroke-width="10" />
              <circle
                cx="60"
                cy="60"
                r="48"
                fill="none"
                stroke="#1482F5"
                stroke-width="10"
                stroke-linecap="round"
                :stroke-dasharray="ringCircumference"
                :stroke-dashoffset="ringOffset"
                transform="rotate(-90 60 60)"
                class="ring-progress"
              />
            </svg>
            <div class="ring-center">
              <strong>{{ kbRate }}%</strong>
              <span>已入库</span>
            </div>
          </div>

          <dl class="summary-rows">
            <div class="summary-row">
              <dt>药品库总量</dt>
              <dd>{{ drugStats.total }} 种</dd>
            </div>
            <div class="summary-row">
              <dt>已进依尼知识库</dt>
              <dd class="val-mint">{{ drugStats.inKb }} 种</dd>
            </div>
            <div class="summary-row">
              <dt>国药准字收录</dt>
              <dd>{{ drugStats.national }} 种（{{ nationalRate }}%）</dd>
            </div>
            <div class="summary-row">
              <dt>积分商城在售 / 低库存</dt>
              <dd>{{ onSaleCount }} 件 / <span :class="{ 'val-warn': lowStockCount > 0 }">{{ lowStockCount }} 件</span></dd>
            </div>
          </dl>
        </div>
      </article>

      <article class="viz-card category-card">
        <header class="viz-card__head">
          <div>
            <h2>药品库分类分布</h2>
            <p>按药品库所属分类统计当前收录数量</p>
          </div>
          <span class="stock-summary">共 {{ categoryCount }} 个分类 · {{ drugStats.total }} 种</span>
        </header>
        <div ref="categoryBarRef" class="chart-stock-box"></div>
      </article>
    </section>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import * as echarts from 'echarts'
import 'echarts-gl'
import { get } from '@/utils/request'
import { useTheme } from '../composables/useTheme'

const { isDark } = useTheme()

const chart3dRef = ref(null)
const orderDonutRef = ref(null)
const categoryBarRef = ref(null)
let chart3d = null
let orderDonut = null
let categoryBar = null

const autoRotate = ref(true)
const summary = ref({ totalUsers: 0, totalOrders: 0, totalProducts: 0, totalFeedbacks: 0 })
const drugs = ref([])
const orders = ref([])
const products = ref([])
const wallets = ref([])

const animatedValues = reactive([0, 0, 0, 0])

const kpiCards = computed(() => [
  {
    key: 'totalUsers',
    label: '注册用户总数',
    tag: '用户',
    tone: 'blue',
    stroke: '#1482F5',
    sparkPath: 'M2 22 C14 20, 20 12, 32 14 C44 16, 54 6, 70 4',
    sub: `已开通积分钱包 ${wallets.value.filter(w => w.walletExists).length} 人`
  },
  {
    key: 'totalOrders',
    label: '商城订单总量',
    tag: '履约',
    tone: 'mint',
    stroke: '#17B897',
    sparkPath: 'M2 20 C16 22, 26 16, 38 12 C50 8, 60 11, 70 5',
    sub: `已送达 ${orders.value.filter(o => o.status === 'delivered').length} 单`
  },
  {
    key: 'totalProducts',
    label: '积分商城商品',
    tag: '商品',
    tone: 'amber',
    stroke: '#D98A2B',
    sparkPath: 'M2 18 C14 14, 28 20, 40 13 C52 6, 62 12, 70 8',
    sub: `当前上架 ${products.value.filter(p => p.status === 'on').length} 件`
  },
  {
    key: 'totalFeedbacks',
    label: '用户反馈工单',
    tag: '服务',
    tone: 'navy',
    stroke: isDark.value ? '#6E93C8' : '#0B2447',
    sparkPath: 'M2 23 C18 18, 28 19, 42 12 C54 6, 62 9, 70 6',
    sub: 'App 端用药与体验反馈'
  }
])

const drugStats = computed(() => {
  const total = drugs.value.length
  const inKb = drugs.value.filter(d => d.status === 'in_kb').length
  const national = drugs.value.filter(d => d.isNationalDrug).length
  return { total, inKb, national }
})

const kbRate = computed(() =>
  drugStats.value.total ? Math.round((drugStats.value.inKb / drugStats.value.total) * 100) : 0
)

const nationalRate = computed(() =>
  drugStats.value.total ? Math.round((drugStats.value.national / drugStats.value.total) * 100) : 0
)

const totalPoints = computed(() =>
  wallets.value.reduce((sum, w) => sum + (w.pointsBalance || 0), 0)
)

const lowStockCount = computed(() =>
  products.value.filter(p => (p.stock ?? 0) < 10).length
)

const onSaleCount = computed(() =>
  products.value.filter(p => p.status === 'on').length
)

const ringCircumference = 2 * Math.PI * 48
const ringOffset = computed(() => ringCircumference * (1 - kbRate.value / 100))

const categoryStats = computed(() => {
  const map = new Map()
  for (const d of drugs.value) {
    const cat = d.category || '其他'
    map.set(cat, (map.get(cat) || 0) + 1)
  }
  return Array.from(map.entries())
    .map(([name, count]) => ({ name, count }))
    .sort((a, b) => b.count - a.count)
})

const categoryCount = computed(() => categoryStats.value.length)

function animateKpis(data) {
  const keys = ['totalUsers', 'totalOrders', 'totalProducts', 'totalFeedbacks']
  keys.forEach((key, idx) => {
    const target = Number(data[key] || 0)
    const duration = 850
    const start = performance.now()
    function tick(now) {
      const p = Math.min((now - start) / duration, 1)
      const eased = 1 - Math.pow(1 - p, 3)
      animatedValues[idx] = Math.round(target * eased)
      if (p < 1) requestAnimationFrame(tick)
    }
    requestAnimationFrame(tick)
  })
}

function getChartPalette() {
  const dark = isDark.value
  return {
    axis: dark ? '#2C3E57' : '#cbd9e7',
    label: dark ? '#A5B7CC' : '#475E75',
    muted: dark ? '#8096AE' : '#7D92A8',
    split: dark ? '#223249' : '#e6eff7',
    splitDashed: dark ? '#223249' : '#eef3f8',
    navy: dark ? '#6E93C8' : '#0B2447',
    heading: dark ? '#E6EEF8' : '#0B2447',
    tooltipBg: dark ? 'rgba(30, 44, 66, 0.96)' : 'rgba(11, 36, 71, 0.92)'
  }
}

function render3dChart(animate = true) {
  if (!chart3dRef.value) return
  if (!chart3d) chart3d = echarts.init(chart3dRef.value)

  // 按药品分类聚合「已进知识库 / 待进知识库」真实数量
  const catMap = new Map()
  for (const d of drugs.value) {
    const cat = d.category || '其他'
    if (!catMap.has(cat)) catMap.set(cat, { inKb: 0, notKb: 0 })
    const item = catMap.get(cat)
    if (d.status === 'in_kb') item.inKb += 1
    else item.notKb += 1
  }

  const categories = catMap.size
    ? Array.from(catMap.keys()).slice(0, 6)
    : ['化学药品', '中成药', '生物制品', '进口药品', '其他']

  const yLabels = ['已进知识库', '待进知识库']
  const barData = []
  let maxVal = 1

  categories.forEach((cat, xIdx) => {
    const entry = catMap.get(cat) || { inKb: 0, notKb: 0 }
    maxVal = Math.max(maxVal, entry.inKb, entry.notKb)
    barData.push({
      value: [xIdx, 0, entry.inKb],
      itemStyle: { color: '#17B897' }
    })
    barData.push({
      value: [xIdx, 1, entry.notKb],
      itemStyle: { color: '#1482F5' }
    })
  })

  const p = getChartPalette()
  chart3d.setOption({
    animation: animate,
    tooltip: {
      backgroundColor: p.tooltipBg,
      borderWidth: 0,
      textStyle: { color: '#ffffff', fontSize: 12 },
      formatter: (params) => {
        const [x, y, z] = params.value
        return `<div style="font-weight:600;margin-bottom:3px">${categories[x]}</div>${yLabels[y]}：<strong>${z}</strong> 种`
      }
    },
    xAxis3D: {
      type: 'category',
      name: '',
      data: categories,
      axisLine: { lineStyle: { color: p.axis } },
      axisLabel: { color: p.label, fontSize: 11, margin: 10 }
    },
    yAxis3D: {
      type: 'category',
      name: '',
      data: yLabels,
      axisLine: { lineStyle: { color: p.axis } },
      axisLabel: { color: p.label, fontSize: 11, margin: 10 }
    },
    zAxis3D: {
      type: 'value',
      name: '药品数',
      minInterval: 1,
      max: Math.max(maxVal + 1, 4),
      nameTextStyle: { color: p.muted, fontSize: 11 },
      axisLine: { lineStyle: { color: p.axis } },
      axisLabel: { color: p.muted, fontSize: 10 },
      splitLine: { lineStyle: { color: p.split } }
    },
    grid3D: {
      boxWidth: 118,
      boxDepth: 48,
      boxHeight: 62,
      environment: 'none',
      axisLine: { lineStyle: { color: p.axis } },
      axisTick: { lineStyle: { color: p.axis } },
      splitLine: { lineStyle: { color: p.split, width: 1 } },
      viewControl: {
        projection: 'perspective',
        autoRotate: autoRotate.value,
        autoRotateSpeed: 8,
        autoRotateAfterStill: 4,
        alpha: 24,
        beta: 32,
        distance: 185,
        minDistance: 120,
        maxDistance: 280
      },
      light: {
        main: { intensity: 1.15, shadow: true, alpha: 42, beta: 36 },
        ambient: { intensity: 0.45 }
      }
    },
    series: [
      {
        type: 'bar3D',
        data: barData,
        shading: 'lambert',
        bevelSize: 0.25,
        bevelSmoothness: 2,
        barSize: 14,
        emphasis: {
          label: { show: false },
          itemStyle: { color: p.navy }
        }
      }
    ]
  }, true)
}

function toggleAutoRotate() {
  autoRotate.value = !autoRotate.value
  if (chart3d) {
    chart3d.setOption({
      grid3D: { viewControl: { autoRotate: autoRotate.value } }
    })
  }
}

function renderOrderDonut(animate = true) {
  if (!orderDonutRef.value) return
  if (!orderDonut) orderDonut = echarts.init(orderDonutRef.value)

  const p = getChartPalette()
  const statusMeta = [
    { key: 'created', name: '已创建', color: '#D98A2B' },
    { key: 'paid', name: '已支付', color: '#54A9FF' },
    { key: 'packing', name: '打包中', color: '#1482F5' },
    { key: 'shipping', name: '配送中', color: p.navy },
    { key: 'delivered', name: '已送达', color: '#17B897' }
  ]

  const counts = Object.fromEntries(statusMeta.map(s => [s.key, 0]))
  for (const o of orders.value) {
    if (counts[o.status] != null) counts[o.status] += 1
  }

  const seriesData = statusMeta.map(s => ({
    name: s.name,
    value: counts[s.key],
    itemStyle: { color: s.color }
  }))

  orderDonut.setOption({
    animation: animate,
    tooltip: {
      trigger: 'item',
      backgroundColor: p.tooltipBg,
      borderWidth: 0,
      textStyle: { color: '#ffffff', fontSize: 12 },
      formatter: '{b}：<strong>{c}</strong> 单（{d}%）'
    },
    legend: {
      bottom: 0,
      icon: 'circle',
      itemWidth: 8,
      itemHeight: 8,
      itemGap: 14,
      textStyle: { color: p.label, fontSize: 11 }
    },
    series: [
      {
        type: 'pie',
        radius: ['56%', '76%'],
        center: ['50%', '43%'],
        padAngle: 3,
        itemStyle: { borderRadius: 6 },
        label: {
          show: true,
          position: 'center',
          formatter: () => `{num|${orders.value.length}}\n{lbl|总订单}`,
          rich: {
            num: {
              fontFamily: 'Outfit, sans-serif',
              fontSize: 24,
              fontWeight: 700,
              color: p.heading,
              lineHeight: 30
            },
            lbl: {
              fontSize: 11,
              color: p.muted,
              lineHeight: 18
            }
          }
        },
        emphasis: { scale: true, scaleSize: 6 },
        data: seriesData
      }
    ]
  }, true)
}

function renderCategoryBar(animate = true) {
  if (!categoryBarRef.value) return
  if (!categoryBar) categoryBar = echarts.init(categoryBarRef.value)

  // 按药品分类数量降序展示（ECharts 横向柱图从下往上排，故 reverse）
  const list = [...categoryStats.value].slice(0, 7).reverse()
  const names = list.map(item => item.name)
  const values = list.map(item => ({
    value: item.count,
    itemStyle: {
      borderRadius: [0, 6, 6, 0],
      color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
        { offset: 0, color: '#54A9FF' },
        { offset: 1, color: '#1482F5' }
      ])
    }
  }))

  const p = getChartPalette()
  categoryBar.setOption({
    animation: animate,
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      backgroundColor: p.tooltipBg,
      borderWidth: 0,
      textStyle: { color: '#ffffff', fontSize: 12 },
      formatter: (params) => {
        const p = params[0]
        return `${p.name}：<strong>${p.value}</strong> 种`
      }
    },
    grid: { top: 8, right: 42, bottom: 8, left: 10, containLabel: true },
    xAxis: {
      type: 'value',
      minInterval: 1,
      splitLine: { lineStyle: { color: p.splitDashed, type: 'dashed' } },
      axisLabel: { color: p.muted, fontSize: 11 }
    },
    yAxis: {
      type: 'category',
      data: names.length ? names : ['暂无分类数据'],
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: p.label, fontSize: 11 }
    },
    series: [
      {
        type: 'bar',
        barWidth: 14,
        data: values.length ? values : [{ value: 0 }],
        label: {
          show: values.length > 0,
          position: 'right',
          color: p.heading,
          fontFamily: 'Outfit, sans-serif',
          fontWeight: 600,
          fontSize: 11,
          formatter: '{c} 种'
        }
      }
    ]
  }, true)
}

watch(isDark, () => {
  render3dChart(false)
  renderOrderDonut(false)
  renderCategoryBar(false)
})

function handleResize() {
  chart3d?.resize()
  orderDonut?.resize()
  categoryBar?.resize()
}

onMounted(async () => {
  window.addEventListener('resize', handleResize)
  // 并行拉取真实管理端数据，单接口失败不阻塞其余图表
  const [sumRes, drugRes, orderRes, prodRes, walletRes] = await Promise.allSettled([
    get('/admin/dashboard/summary'),
    get('/admin/medicine-library/list'),
    get('/admin/orders'),
    get('/admin/products'),
    get('/admin/points/wallets')
  ])

  if (sumRes.status === 'fulfilled' && sumRes.value) {
    summary.value = sumRes.value
    animateKpis(sumRes.value)
  }
  if (drugRes.status === 'fulfilled' && Array.isArray(drugRes.value)) drugs.value = drugRes.value
  if (orderRes.status === 'fulfilled' && Array.isArray(orderRes.value)) orders.value = orderRes.value
  if (prodRes.status === 'fulfilled' && Array.isArray(prodRes.value)) products.value = prodRes.value
  if (walletRes.status === 'fulfilled' && Array.isArray(walletRes.value)) wallets.value = walletRes.value

  await nextTick()
  render3dChart()
  renderOrderDonut()
  renderCategoryBar()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  chart3d?.dispose()
  orderDonut?.dispose()
  categoryBar?.dispose()
})
</script>

<style scoped>
.dashboard {
  gap: 18px;
}

/* ─── 顶部 4 列动效 KPI 卡片 ─── */
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.kpi-card {
  padding: 18px 20px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-lg);
  background: var(--bg-card);
  box-shadow: var(--shadow-sm);
  display: flex;
  flex-direction: column;
  gap: 10px;
  transition: border-color var(--duration-fast) var(--ease-out), transform var(--duration-fast) var(--ease-out), box-shadow var(--duration-fast) var(--ease-out);
}

.kpi-card:hover {
  border-color: var(--border);
  transform: translateY(-2px);
  box-shadow: var(--shadow-md);
}

.kpi-card__head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.kpi-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}
.kpi-dot--blue { background: var(--primary); }
.kpi-dot--mint { background: var(--accent); }
.kpi-dot--amber { background: var(--accent-amber); }
.kpi-dot--navy { background: var(--dot-navy); }

.kpi-label {
  font-size: 0.82rem;
  font-weight: 500;
  color: var(--text-secondary);
}

.kpi-tag {
  margin-left: auto;
  padding: 1px 7px;
  border-radius: 5px;
  background: var(--bg-root);
  color: var(--text-tertiary);
  font-size: 0.7rem;
  font-weight: 500;
}

.kpi-card__body {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px;
}

.kpi-value {
  font-family: 'Outfit', sans-serif;
  font-size: 1.9rem;
  font-weight: 700;
  line-height: 1;
  color: var(--text-heading);
  font-variant-numeric: tabular-nums;
}

.kpi-spark {
  width: 72px;
  height: 28px;
  flex-shrink: 0;
  opacity: 0.85;
}

.kpi-sub {
  margin: 0;
  font-size: 0.76rem;
  color: var(--text-tertiary);
}

/* ─── 核心可视化双栏 ─── */
.viz-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(320px, 0.85fr);
  gap: 16px;
}

.viz-card {
  padding: 20px 22px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-xl);
  background: var(--bg-card);
  box-shadow: var(--shadow-sm);
  display: flex;
  flex-direction: column;
}

.viz-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.viz-card__head h2 {
  margin: 0;
  font-size: 0.98rem;
  font-weight: 600;
  color: var(--text-heading);
}

.viz-card__head p {
  margin: 3px 0 0;
  font-size: 0.78rem;
  color: var(--text-tertiary);
}

.viz-controls {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 0.76rem;
  color: var(--text-secondary);
}

.legend-item i {
  width: 8px;
  height: 8px;
  border-radius: 2px;
}
.lg-mint { background: var(--accent); }
.lg-blue { background: var(--primary); }

.rotate-btn {
  height: 28px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: 6px;
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 0.74rem;
  font-weight: 500;
  transition: border-color var(--duration-fast), color var(--duration-fast), background var(--duration-fast);
}

.rotate-btn:hover,
.rotate-btn.active {
  border-color: var(--primary);
  background: var(--primary-ghost);
  color: var(--primary-dark);
}

.chart-3d-box {
  width: 100%;
  height: 330px;
}

.live-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 9px;
  border-radius: var(--radius-full);
  background: var(--accent-soft);
  color: var(--text-mint);
  font-size: 0.72rem;
  font-weight: 600;
}

.live-pill i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--accent);
  animation: pulse 2s ease-in-out infinite;
}

@keyframes pulse {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.45; transform: scale(0.8); }
}

.chart-donut-box {
  width: 100%;
  height: 246px;
}

.donut-stats {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
  margin-top: 12px;
  padding-top: 14px;
  border-top: 1px solid var(--border-light);
}

.donut-stat {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.donut-stat span {
  font-size: 0.74rem;
  color: var(--text-tertiary);
}

.donut-stat strong {
  font-family: 'Outfit', sans-serif;
  font-size: 1.08rem;
  font-weight: 700;
  color: var(--text-heading);
  font-variant-numeric: tabular-nums;
}

.donut-stat strong.warn {
  color: var(--text-amber);
}

/* ─── 底部双栏 ─── */
.bottom-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.35fr);
  gap: 16px;
}

.coverage-body {
  display: flex;
  align-items: center;
  gap: 24px;
  flex: 1;
  padding-top: 6px;
}

.ring-wrap {
  position: relative;
  width: 124px;
  height: 124px;
  flex-shrink: 0;
}

.ring-svg {
  width: 100%;
  height: 100%;
  display: block;
}

.ring-progress {
  transition: stroke-dashoffset 680ms cubic-bezier(0.22, 1, 0.36, 1);
}

.ring-center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}

.ring-center strong {
  font-family: 'Outfit', sans-serif;
  font-size: 1.45rem;
  font-weight: 700;
  line-height: 1.1;
  color: var(--text-heading);
}

.ring-center span {
  margin-top: 2px;
  font-size: 0.72rem;
  color: var(--text-tertiary);
}

.summary-rows {
  flex: 1;
  margin: 0;
  display: flex;
  flex-direction: column;
}

.summary-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid var(--border-light);
  font-size: 0.84rem;
}

.summary-row:last-child {
  border-bottom: none;
}

.summary-row dt {
  color: var(--text-secondary);
}

.summary-row dd {
  margin: 0;
  font-family: 'Outfit', 'PingFang SC', sans-serif;
  font-weight: 600;
  color: var(--text-heading);
  font-variant-numeric: tabular-nums;
}

.val-mint {
  color: var(--text-mint) !important;
}

.val-warn {
  color: var(--text-amber);
}

.stock-summary {
  padding: 3px 10px;
  border-radius: var(--radius-full);
  background: var(--bg-root);
  border: 1px solid var(--border-light);
  font-size: 0.75rem;
  font-weight: 500;
  color: var(--text-secondary);
  white-space: nowrap;
}

.chart-stock-box {
  width: 100%;
  height: 196px;
}

@media (max-width: 1180px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .viz-grid,
  .bottom-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .kpi-grid {
    grid-template-columns: 1fr;
  }
}
</style>
