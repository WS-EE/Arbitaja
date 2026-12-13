<script setup lang="ts">
import DataTable from '@/components/generic/table/DataTable.vue'
import { computed, ref, watch } from 'vue'
import PulseLoader from 'vue-spinner/src/PulseLoader.vue'
import { apiClient, type CriterionResultResponse } from '@/services/api'
import { formatScore } from '@/utils/format'

// One competitor's current points per criterion. Rendered only while the row is open, so it loads
// when the row is first expanded and again whenever the parent's results refresh (refreshKey).
const props = defineProps<{
    competitionId: number
    competitorId: number
    refreshKey: number
}>()

const criteria = ref<CriterionResultResponse[]>([])
const isLoading = ref(true)
const error = ref('')
// The backend fills recorded_by only for viewers with VIEW_UNPUBLISHED_RESULTS (admins), so the
// column appears exactly for them.
const showRecordedBy = computed(() => criteria.value.some((c) => c.recorded_by))

let request = 0
const load = async () => {
    const current = ++request
    const response = await apiClient.scoring.dashboard.criteriaForCompetitor(props.competitionId, props.competitorId)
    if (current !== request) return // a newer request has been sent meanwhile
    isLoading.value = false
    if (!response.success) {
        // Shown inside the row, not as an alert: auto refresh would repeat the alert every few seconds.
        error.value = response.error.message
        return
    }
    error.value = ''
    criteria.value = [...response.data.criteria]
}

watch(() => props.refreshKey, load, { immediate: true })
</script>

<template>
    <div v-if="isLoading" class="py-2"><PulseLoader size="8px" /></div>
    <p v-else-if="error" class="text-danger small mb-0">Couldn't load the points per criterion: {{ error }}</p>
    <p v-else-if="!criteria.length" class="text-muted small mb-0">No criteria in this competition.</p>
    <DataTable v-else small class="mb-0">
        <thead>
            <tr>
                <th scope="col">Criterion</th>
                <th scope="col" class="text-end">Points</th>
                <th v-if="showRecordedBy" scope="col">Recorded by</th>
            </tr>
        </thead>
        <tbody>
            <tr v-for="criterion in criteria" :key="criterion.criterion_id">
                <td>{{ criterion.criterion_name }}</td>
                <td class="text-end">
                    {{ formatScore(criterion.points) }}<span v-if="criterion.total_points != null" class="text-muted"> / {{ formatScore(criterion.total_points) }}</span>
                </td>
                <td v-if="showRecordedBy" class="text-muted">{{ criterion.recorded_by ?? '' }}</td>
            </tr>
        </tbody>
    </DataTable>
</template>
