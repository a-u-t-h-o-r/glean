<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { init, use, type ECharts } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { useAdminStore } from '@/stores/admin'
import { COPY } from '@/utils/copy'

/**
 * 管理台看板（B77）。
 *
 * ECharts 只在这里 import：本组件由路由懒加载，webpack/rollup 会把它连同 echarts 一起
 * 切进 `/admin` 的 chunk，主 bundle 不变（验收时对比 dist 里 index-*.js 体积）。
 * 只按需注册 Line/Bar/Pie + 三个组件 + Canvas 渲染器，避免整包 1MB。
 */

use([LineChart, BarChart, PieChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])

const admin = useAdminStore()
const trendRef = ref<HTMLElement | null>(null)
const purposeRef = ref<HTMLElement | null>(null)
const updatedAt = ref<string | null>(null)

let trendChart: ECharts | null = null
let purposeChart: ECharts | null = null
let observer: ResizeObserver | null = null

const stats = computed(() => admin.stats)
const denied = computed(() => admin.capability === 'denied')
const hasTrend = computed(() => (stats.value?.byDay.length ?? 0) > 0)
const hasPurpose = computed(() => (stats.value?.byPurpose.length ?? 0) > 0)

const numberFormat = new Intl.NumberFormat('zh-CN')

function fmt(value: number | null | undefined): string {
  return typeof value === 'number' ? numberFormat.format(value) : '—'
}

function fmtCost(value: number | null | undefined): string {
  return typeof value === 'number' ? value.toFixed(2) : '—'
}

const TREND_STYLE = {
  grid: { left: 8, right: 16, top: 24, bottom: 8, containLabel: true },
  tooltip: { trigger: 'axis' as const },
  xAxis: { type: 'category' as const, boundaryGap: false, axisLabel: { color: '#9aa4b2' }, axisLine: { lineStyle: { color: '#262b36' } } },
  yAxis: {
    type: 'value' as const,
    splitLine: { lineStyle: { color: '#262b36' } },
    axisLabel: { color: '#9aa4b2' },
  },
  series: [
    {
      type: 'line' as const,
      smooth: true,
      symbolSize: 6,
      name: COPY.admin.kpiCalls,
      lineStyle: { width: 2, color: '#5b8def' },
      itemStyle: { color: '#5b8def' },
      areaStyle: { color: 'rgba(91,141,239,0.18)' },
      data: [] as number[],
    },
  ],
}

const PURPOSE_STYLE = {
  tooltip: { trigger: 'item' as const },
  legend: { bottom: 0, textStyle: { color: '#9aa4b2' } },
  series: [
    {
      type: 'pie' as const,
      radius: ['46%', '70%'],
      center: ['50%', '44%'],
      itemStyle: { borderColor: '#171a21', borderWidth: 2 },
      label: { color: '#e6e8ec', formatter: '{b} {d}%' },
      data: [] as { name: string; value: number }[],
    },
  ],
}

function ensureCharts(): void {
  if (trendRef.value && !trendChart) trendChart = init(trendRef.value, undefined, { renderer: 'canvas' })
  if (purposeRef.value && !purposeChart) purposeChart = init(purposeRef.value, undefined, { renderer: 'canvas' })
}

function renderCharts(): void {
  ensureCharts()
  const current = stats.value
  if (!current) return
  if (trendChart) {
    trendChart.setOption({
      ...TREND_STYLE,
      xAxis: { ...TREND_STYLE.xAxis, data: current.byDay.map((point) => point.date) },
      series: [{ ...TREND_STYLE.series[0], data: current.byDay.map((point) => point.calls) }],
    })
  }
  if (purposeChart) {
    purposeChart.setOption({
      ...PURPOSE_STYLE,
      series: [
        {
          ...PURPOSE_STYLE.series[0],
          data: current.byPurpose.map((slice) => ({ name: slice.purpose, value: slice.calls })),
        },
      ],
    })
  }
}

async function refresh(): Promise<void> {
  await admin.loadStats()
  updatedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
  renderCharts()
}

onMounted(async () => {
  await admin.ensure()
  if (denied.value) return
  await refresh()
  if (typeof ResizeObserver !== 'undefined') {
    observer = new ResizeObserver(() => {
      trendChart?.resize()
      purposeChart?.resize()
    })
    if (trendRef.value) observer.observe(trendRef.value)
    if (purposeRef.value) observer.observe(purposeRef.value)
  }
})

watch(stats, () => renderCharts())

onBeforeUnmount(() => {
  observer?.disconnect()
  observer = null
  trendChart?.dispose()
  purposeChart?.dispose()
  trendChart = null
  purposeChart = null
})
</script>

<template>
  <section class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1 class="admin-page__title" tabindex="-1">{{ COPY.admin.dashboardTitle }}</h1>
        <p class="admin-page__hint">{{ COPY.admin.dashboardIntro }}</p>
      </div>
      <div class="admin-page__actions">
        <span v-if="updatedAt" class="admin-page__stamp">{{ COPY.admin.updatedAt }} {{ updatedAt }}</span>
        <el-button size="small" :loading="admin.loading" @click="refresh">{{ COPY.admin.refresh }}</el-button>
      </div>
    </header>

    <el-alert v-if="denied" class="admin-denied" type="warning" :closable="false" show-icon>
      <span class="admin-denied__title">{{ COPY.admin.denied }}</span>
      <span class="admin-denied__hint">{{ COPY.admin.deniedHint }}</span>
    </el-alert>

    <template v-else>
      <el-alert v-if="admin.error" class="admin-error" type="error" :closable="false" show-icon :title="COPY.admin.loadFailed" />

      <section class="admin-kpis" aria-live="polite">
        <article class="admin-kpi">
          <span class="admin-kpi__label">{{ COPY.admin.kpiCalls }}</span>
          <strong class="admin-kpi__value">{{ fmt(stats?.totalCalls) }}</strong>
        </article>
        <article class="admin-kpi">
          <span class="admin-kpi__label">{{ COPY.admin.kpiTokensIn }}</span>
          <strong class="admin-kpi__value">{{ fmt(stats?.totalTokensIn) }}</strong>
        </article>
        <article class="admin-kpi">
          <span class="admin-kpi__label">{{ COPY.admin.kpiTokensOut }}</span>
          <strong class="admin-kpi__value">{{ fmt(stats?.totalTokensOut) }}</strong>
        </article>
        <article class="admin-kpi">
          <span class="admin-kpi__label">{{ COPY.admin.kpiCost }}</span>
          <strong class="admin-kpi__value">{{ fmtCost(stats?.estimatedCostCny) }}</strong>
          <el-tag v-if="stats" class="admin-kpi__flag" size="small" :type="stats.costNote ? 'warning' : 'success'" effect="plain">
            {{ stats.costNote ?? COPY.admin.costCalibrated }}
          </el-tag>
        </article>
      </section>

      <section class="admin-grid">
        <article class="admin-card">
          <h2 class="admin-card__title">{{ COPY.admin.trendTitle }}</h2>
          <div v-if="hasTrend" ref="trendRef" class="admin-chart" role="img" :aria-label="COPY.admin.trendTitle"></div>
          <p v-else class="admin-card__empty">{{ COPY.admin.trendEmpty }}</p>
        </article>
        <article class="admin-card">
          <h2 class="admin-card__title">{{ COPY.admin.purposeTitle }}</h2>
          <div v-if="hasPurpose" ref="purposeRef" class="admin-chart" role="img" :aria-label="COPY.admin.purposeTitle"></div>
          <p v-else class="admin-card__empty">{{ COPY.admin.purposeEmpty }}</p>
        </article>
      </section>
    </template>
  </section>
</template>

<style scoped>
.admin-page__head {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 20px;
}

.admin-page__title {
  margin: 0 0 4px;
  font-size: 20px;
  font-weight: 600;
}

.admin-page__title:focus {
  outline: none;
}

.admin-page__hint {
  margin: 0;
  color: var(--admin-muted);
  font-size: 13px;
}

.admin-page__actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
}

.admin-page__stamp {
  color: var(--admin-muted);
  font-size: 12px;
}

.admin-denied,
.admin-error {
  margin-bottom: 16px;
}

.admin-denied__title {
  display: block;
  font-weight: 600;
}

.admin-denied__hint {
  display: block;
  margin-top: 2px;
  font-size: 12px;
}

.admin-kpis {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 20px;
}

.admin-kpi {
  padding: 16px;
  border: 1px solid var(--admin-border);
  border-radius: 12px;
  background: var(--admin-panel);
}

.admin-kpi__label {
  display: block;
  color: var(--admin-muted);
  font-size: 12px;
}

.admin-kpi__value {
  display: block;
  margin-top: 8px;
  font-size: 24px;
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}

.admin-kpi__flag {
  margin-top: 10px;
}

.admin-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.4fr) minmax(0, 1fr);
  gap: 16px;
}

.admin-card {
  padding: 16px;
  border: 1px solid var(--admin-border);
  border-radius: 12px;
  background: var(--admin-panel);
  min-width: 0;
}

.admin-card__title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 600;
}

.admin-card__empty {
  margin: 24px 0;
  color: var(--admin-muted);
  font-size: 13px;
  text-align: center;
}

.admin-chart {
  width: 100%;
  height: 260px;
}

@media (max-width: 1279px) {
  .admin-kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .admin-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
