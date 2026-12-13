<script setup lang="ts">
import { formatDateTimeSeconds } from '@/utils/format'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { usePagedList } from '@/composables/usePagedList'
import { apiClient } from '@/services/api'
import type { HistoryFilterOptionsResponse, ScoreChangeResponse, ScoreChangesFilter } from '@/services/api'
import PaginationControls from '@/components/generic/PaginationControls.vue'

/**
 * Score changes of one competition (spec 0024): corrections, deletes and restores, newest first.
 * Needs VIEW_SCORING_HISTORY in the competition; the backend answers 403 without it.
 */
const route = useRoute()
const competitionId = computed(() => Number(route.params.id))

const options = ref<HistoryFilterOptionsResponse>({ competitors: [], criteria: [] })
const competitorFilter = ref<number | ''>('')
const criterionFilter = ref<number | ''>('')
const personFilter = ref('')
const filter = computed<ScoreChangesFilter>(() => ({
    competitor_id: competitorFilter.value === '' ? undefined : competitorFilter.value,
    criteria_id: criterionFilter.value === '' ? undefined : criterionFilter.value,
    person: personFilter.value.trim() || undefined,
}))

const { items: changes, page, pageSize, totalElements, totalPages, isLoading, error, load, goToPage } =
    usePagedList<ScoreChangeResponse>((params) => apiClient.scoring.history.changes(competitionId.value, params, filter.value))

const reload = () => { page.value = 0; load() }
watch([filter, competitionId], reload)
onMounted(async () => {
    const response = await apiClient.scoring.history.filters(competitionId.value)
    if (response.success) options.value = response.data
    await load()
})

const kindLabel: Record<string, string> = { CORRECTED: 'Corrected', DELETED: 'Deleted', RESTORED: 'Restored' }
const kindClass: Record<string, string> = { CORRECTED: 'text-bg-info', DELETED: 'text-bg-danger', RESTORED: 'text-bg-success' }
const filterText = (change: ScoreChangeResponse) =>
    change.filter && Object.keys(change.filter).length ? JSON.stringify(change.filter) : ''
</script>

<template>
    <div class="container">
        <div class="d-flex align-items-center mt-3 mb-2">
            <h3 class="me-auto mb-0">Score changes</h3>
            <router-link :to="`/competition/${competitionId}`" class="btn btn-sm btn-outline-secondary">Back to the competition</router-link>
        </div>
        <div class="row g-2 mb-3">
            <div class="col-md-4">
                <select v-model="competitorFilter" class="form-select form-select-sm" aria-label="Competitor">
                    <option value="">All competitors</option>
                    <option v-for="c in options.competitors" :key="c.id" :value="c.id">{{ c.name }}</option>
                </select>
            </div>
            <div class="col-md-4">
                <select v-model="criterionFilter" class="form-select form-select-sm" aria-label="Criterion">
                    <option value="">All criteria</option>
                    <option v-for="c in options.criteria" :key="c.id" :value="c.id">{{ c.name }}</option>
                </select>
            </div>
            <div class="col-md-4">
                <input v-model.lazy="personFilter" class="form-control form-control-sm" placeholder="Person (username)" aria-label="Person" />
            </div>
        </div>
        <div v-if="error" class="alert alert-danger">{{ error }}</div>
        <div v-if="!isLoading && changes.length === 0" class="text-center text-muted p-3">No changes.</div>
        <div v-for="(change, index) in changes" :key="index" class="border rounded p-2 mb-2">
            <div class="d-flex flex-wrap gap-2 align-items-center">
                <span class="badge" :class="kindClass[change.kind]">{{ kindLabel[change.kind] ?? change.kind }}</span>
                <span>{{ formatDateTimeSeconds(change.at) }} by {{ change.by ?? '—' }}</span>
            </div>
            <div v-if="change.kind === 'CORRECTED'" class="small mt-1">
                {{ change.competitor_name }}, {{ change.criteria_name }} at {{ formatDateTimeSeconds(change.score_time) }}:
                {{ change.old_points }} → {{ change.new_points }}
                <span class="text-muted">(originally recorded by {{ change.original_recorded_by ?? '—' }})</span>
            </div>
            <div v-else class="small mt-1">
                {{ change.row_count }} row(s)
                <span v-if="change.competitor_name">· {{ change.competitor_name }}</span>
                <span v-if="change.criteria_name">· {{ change.criteria_name }}</span>
                <span v-if="filterText(change)" class="text-muted font-monospace"> · filter {{ filterText(change) }}</span>
            </div>
            <div v-if="change.reason" class="small mt-1">Reason: {{ change.reason }}</div>
        </div>
        <PaginationControls
            :page="page"
            :total-pages="totalPages"
            :total-elements="totalElements"
            :page-size="pageSize"
            @go-to-page="goToPage"
            @update:page-size="pageSize = $event"
        />
    </div>
</template>
