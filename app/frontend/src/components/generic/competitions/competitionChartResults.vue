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
// `large` is for full screen on a projector (spec 0008): bigger text, markers and lines.
const props = defineProps<{
    results: CompetitorDashboardResponse[]
    startTime?: string
    endTime?: string
    large?: boolean
}>()

type TooltipParam = { color: string; seriesName: string; value: [string | number, number] }

const chartOption = computed(() => {
    const timestamps = props.results.flatMap(c =>
        (c.results ?? []).map(r => new Date(r.timestamp).getTime())
    )
    const maxTimestamp = timestamps.length ? Math.max(...timestamps) : undefined
    const styles = seriesStyles(props.results.map(c => c.competitor_id))
    // ECharts toggles series by name. Use the stable ID there, and format it for display only.
    const names = new Map(props.results.map(c => [String(c.competitor_id), c.name]))
    const label = (id: string) => names.get(id) ?? id
    const fontSize = props.large ? 20 : 12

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
            textStyle: { fontSize },
            axisPointer: { type: 'cross' },
            // ECharts inserts this string as HTML, so every value from the API is escaped.
            formatter(params: TooltipParam[]) {
                if (!params.length) return ''
                const time = new Date(params[0].value[0]).toLocaleTimeString()
                const lines = params.map(p =>
                    `<span style="color:${escapeHtml(p.color)}">●</span> ${escapeHtml(label(p.seriesName))}: <b>${escapeHtml(p.value[1])}</b>`
                )
                return `${escapeHtml(time)}<br/>${lines.join('<br/>')}`
            },
        },
        legend: {
            bottom: 0,
            type: 'scroll',
            formatter: label,
            textStyle: { fontSize },
            itemWidth: props.large ? 40 : 25,
            itemHeight: props.large ? 20 : 14,
        },
        xAxis: {
            type: 'time',
            // Without bounds ECharts pads a single point out to whole days.
            min: props.startTime,
            // Agents may record after the end time (spec 0023): never cut off the last score.
            max: maxTimestamp !== undefined && props.endTime && maxTimestamp > new Date(props.endTime).getTime()
                ? maxTimestamp : props.endTime,
            name: 'Timestamp',
            nameLocation: 'middle',
            nameGap: props.large ? 45 : 30,
            nameTextStyle: { fontSize },
            axisLabel: { fontSize },
        },
        yAxis: {
            type: 'value',
            name: 'Points',
            nameLocation: 'middle',
            nameGap: props.large ? 60 : 40,
            nameTextStyle: { fontSize },
            axisLabel: { fontSize },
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
                name: String(competitor.competitor_id),
                type: 'line',
                step: 'end',
                symbol: style?.symbol,
                symbolSize: props.large ? 10 : 6,
                color: style?.color,
                lineStyle: { type: style?.lineType, width: props.large ? 3 : 2 },
                // Hovering a line or its legend entry fades the others.
                emphasis: { focus: 'series' },
                data,
            }
        }),
    }
})
</script>

<template>
    <!-- The chart needs a real height: vue-echarts draws at height 100%, which comes out 0 under a min-height only.
         In full screen it takes the screen's height below the heading. -->
    <VChart
        class="w-100"
        :style="{ height: large ? 'calc(100vh - 7rem)' : '420px' }"
        :option="chartOption"
        autoresize
    />
</template>
