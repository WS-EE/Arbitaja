<script setup lang="ts">
import DataTable from '@/components/generic/table/DataTable.vue'
import { computed, ref } from 'vue'
import { useLocalStorage } from '@vueuse/core'
import PaginationControls from '@/components/generic/PaginationControls.vue'
import { useClientPaging } from '@/composables/useClientPaging'
import type { CompetitorDashboardResponse } from '@/services/api'
import { formatScore } from '@/utils/format'
import competitorCriteriaResults from './competitorCriteriaResults.vue'

// The parent (competitionShow) fetches the results and refreshes them; this component only lists them.
// With showDetails, each row can be expanded to show the competitor's points per criterion.
const props = defineProps<{
    results: CompetitorDashboardResponse[]
    competitionId: number
    showDetails: boolean
    refreshKey: number
}>()

const sortedCompetitors = computed(() =>
    [...props.results].sort((a, b) => (b.total_score ?? 0) - (a.total_score ?? 0))
)

// Paged in the browser in rank order (spec 0014). Show all lists everyone; the choice is kept in this browser
// and also applies in full screen (the same component).
const showAll = useLocalStorage('arbitaja.results.showAll', false)
const paging = useClientPaging(sortedCompetitors)
const shownCompetitors = computed(() => (showAll.value ? sortedCompetitors.value : paging.pageItems.value))
const rankOffset = computed(() => (showAll.value ? 0 : paging.page.value * paging.pageSize.value))

const columnCount = computed(() => (props.showDetails ? 4 : 3))

const openRows = ref(new Set<number>())
const toggle = (competitorId: number) => {
    const rows = new Set(openRows.value)
    if (!rows.delete(competitorId)) rows.add(competitorId)
    openRows.value = rows
}
const isOpen = (competitorId: number) => props.showDetails && openRows.value.has(competitorId)
</script>

<template>
    <div class="form-check form-switch mt-3 mb-1">
        <input id="resultsShowAll" v-model="showAll" class="form-check-input" type="checkbox" role="switch" />
        <label class="form-check-label" for="resultsShowAll">Show all</label>
    </div>
    <DataTable>
        <thead>
            <tr>
                <th scope="col">#</th>
                <th scope="col">Name</th>
                <th scope="col">Total Points</th>
                <th v-if="showDetails" scope="col"><span class="visually-hidden">Details</span></th>
            </tr>
        </thead>
        <tbody>
            <template v-for="(competitor, index) in shownCompetitors" :key="competitor.competitor_id">
                <tr :class="{ 'table-active': isOpen(competitor.competitor_id) }">
                    <th scope="row">{{ rankOffset + index + 1 }}</th>
                    <td>{{ competitor.name }}</td>
                    <td>{{ formatScore(competitor.total_score) }}</td>
                    <td v-if="showDetails" class="text-end">
                        <button
                            type="button"
                            class="btn btn-sm btn-outline-secondary"
                            :aria-expanded="isOpen(competitor.competitor_id)"
                            :aria-controls="'criteria-' + competitor.competitor_id"
                            @click="toggle(competitor.competitor_id)"
                        >
                            <i class="bi" :class="isOpen(competitor.competitor_id) ? 'bi-chevron-up' : 'bi-chevron-down'"></i>
                            Criteria
                        </button>
                    </td>
                </tr>
                <tr v-if="isOpen(competitor.competitor_id)" :id="'criteria-' + competitor.competitor_id">
                    <td></td>
                    <td :colspan="columnCount - 1">
                        <competitorCriteriaResults
                            :competition-id="competitionId"
                            :competitor-id="competitor.competitor_id"
                            :refresh-key="refreshKey"
                        />
                    </td>
                </tr>
            </template>
            <tr v-if="!sortedCompetitors.length">
                <td :colspan="columnCount" class="text-muted text-center">No results yet</td>
            </tr>
        </tbody>
    </DataTable>
    <PaginationControls v-if="!showAll" :page="paging.page.value" :total-pages="paging.totalPages.value"
                        :total-elements="paging.totalElements.value" :page-size="paging.pageSize.value"
                        @go-to-page="paging.goToPage" @update:page-size="paging.pageSize.value = $event" />
</template>
