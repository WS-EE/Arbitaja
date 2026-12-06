<script setup lang="ts">
import { computed } from 'vue'
import type { CompetitorDashboardResponse } from '@/services/api'

// The parent (competitionShow) fetches the results and refreshes them; this component only lists them.
const props = defineProps<{
    results: CompetitorDashboardResponse[]
}>()

const sortedCompetitors = computed(() =>
    [...props.results].sort((a, b) => (b.total_score ?? 0) - (a.total_score ?? 0))
)

const formatScore = (score?: number) =>
    (score ?? 0).toLocaleString(undefined, { maximumFractionDigits: 2 })
</script>

<template>
    <table class="table table-striped mt-3">
        <thead>
            <tr>
                <th scope="col">#</th>
                <th scope="col">Name</th>
                <th scope="col">Total Points</th>
            </tr>
        </thead>
        <tbody>
            <tr v-for="(competitor, index) in sortedCompetitors" :key="competitor.competitor_id">
                <th scope="row">{{ index + 1 }}</th>
                <td>{{ competitor.name }}</td>
                <td>{{ formatScore(competitor.total_score) }}</td>
            </tr>
            <tr v-if="!sortedCompetitors.length">
                <td colspan="3" class="text-muted text-center">No results yet</td>
            </tr>
        </tbody>
    </table>
</template>
