<script setup lang="ts">
import { computed } from 'vue'
import VChart from 'vue-echarts'
import { use } from 'echarts/core'
import { LineChart } from 'echarts/charts'
import {
    GridComponent,
    LegendComponent,
    TitleComponent,
    TooltipComponent,
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { CompetitorDashboardResponse } from '@/services/api'
import { escapeHtml } from '@/utils/html'
import { seriesStyles } from './chartStyles'

// Register only what's needed (tree-shakeable)
use([CanvasRenderer, LineChart, GridComponent, TooltipComponent, LegendComponent, TitleComponent])

// The parent (competitionShow) fetches the results and refreshes them; this component only draws.
const props = defineProps<{
    results: CompetitorDashboardResponse[]
    startTime?: string
    endTime?: string
}>()

type TooltipParam = { color: string; seriesName: string; value: [string | number, number] }

const chartOption = computed(() => {
    const timestamps = props.results.flatMap(c =>
        (c.results ?? []).map(r => new Date(r.timestamp).getTime())
    )
    const maxTimestamp = timestamps.length ? Math.max(...timestamps) : undefined
    const styles = seriesStyles(props.results.map(c => c.competitor_id))

    return {
        animation: false,
        grid: {
            left: '3%',
            right: '4%',
            bottom: '12%',
            containLabel: true,
        },
        tooltip: {
            trigger: 'axis',
            axisPointer: { type: 'cross' },
            // ECharts inserts this string as HTML, so every value from the API is escaped.
            formatter(params: TooltipParam[]) {
                if (!params.length) return ''
                const time = new Date(params[0].value[0]).toLocaleTimeString()
                const lines = params.map(p =>
                    `<span style="color:${escapeHtml(p.color)}">●</span> ${escapeHtml(p.seriesName)}: <b>${escapeHtml(p.value[1])}</b>`
                )
                return `${escapeHtml(time)}<br/>${lines.join('<br/>')}`
            },
        },
        legend: {
            bottom: 0,
            type: 'scroll',
        },
        xAxis: {
            type: 'time',
            // Without bounds ECharts pads a single point out to whole days.
            min: props.startTime,
            max: props.endTime,
            name: 'Timestamp',
            nameLocation: 'middle',
            nameGap: 30,
        },
        yAxis: {
            type: 'value',
            name: 'Points',
            nameLocation: 'middle',
            nameGap: 40,
        },
        series: props.results.map((competitor) => {
            const sorted = [...(competitor.results ?? [])]
                .sort((a, b) => new Date(a.timestamp).getTime() - new Date(b.timestamp).getTime())

            const data: [string | number, number][] = sorted.map(r => [r.timestamp, r.point_amount])

            // Extend to the global max timestamp with the last known value
            const last = sorted.at(-1)
            if (last && maxTimestamp !== undefined && new Date(last.timestamp).getTime() < maxTimestamp) {
                data.push([maxTimestamp, last.point_amount])
            }
            const style = styles.get(competitor.competitor_id)
            return {
                id: competitor.competitor_id,
                name: competitor.name,
                type: 'line',
                step: 'end',
                symbol: style?.symbol,
                symbolSize: 6,
                color: style?.color,
                lineStyle: { type: style?.lineType, width: 2 },
                // Hovering a line or its legend entry fades the others.
                emphasis: { focus: 'series' },
                data,
            }
        }),
    }
})
</script>

<template>
    <VChart
        class="w-100"
        style="min-height: 420px;"
        :option="chartOption"
        autoresize
    />
</template>
