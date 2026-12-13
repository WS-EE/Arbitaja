<script setup lang="ts">
import DataTable from '@/components/generic/table/DataTable.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { DateTime } from 'luxon'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { usePagedList } from '@/composables/usePagedList'
import { apiClient } from '@/services/api'
import type {
    CompetitionResponse,
    HistoryFilter,
    HistoryFilterOptionsResponse,
    HistoryRefResponse,
    HistorySummaryResponse,
    ScoringHistoryEntryResponse,
    ScoringHistoryRowResponse,
} from '@/services/api'
import { useUserStore } from '@/stores/userStore'
import PaginationControls from '@/components/generic/PaginationControls.vue'

/**
 * The score history of one competition (spec 0024): the table with its filters, Add score, Correct,
 * Delete, Delete all matching and Restore. The parent shows it only with VIEW_SCORING_HISTORY in the
 * competition; each button checks its own key there, and the backend checks them again.
 */
const props = defineProps<{
    competitionId: number
    competition: CompetitionResponse
    refreshKey: number
}>()
const emit = defineEmits<{ (e: 'changed'): void }>()

const userStore = useUserStore()
const can = (key: string) => userStore.hasPrivilege(key, props.competitionId)

const archived = computed(() => !!props.competition.archived_at)
const published = computed(() => props.competition.publish_scores === true)
const running = computed(() => {
    const now = Date.now()
    return !!props.competition.start_time && !!props.competition.end_time
        && new Date(props.competition.start_time).getTime() <= now && now <= new Date(props.competition.end_time).getTime()
})
const canAdd = computed(() => can('RECORD_SCORING_RESULTS') && running.value && !archived.value)
// Published or archived scores are read-only; the buttons stay away, and the backend answers 409 anyway.
const canCorrect = computed(() => can('EDIT_SCORING_HISTORY') && !published.value && !archived.value)
const canDelete = computed(() => can('DELETE_SCORING_RESULTS') && !published.value && !archived.value)

// Filters
const options = ref<HistoryFilterOptionsResponse>({ competitors: [], criteria: [] })
const competitorFilter = ref<number | ''>('')
const criterionFilter = ref<number | ''>('')
const fromFilter = ref('')
const toFilter = ref('')
const showReplaced = ref(false)
const showDeleted = ref(false)

const toIso = (local: string) => local ? new Date(local).toISOString() : undefined
const filter = computed<HistoryFilter>(() => ({
    competitor_id: competitorFilter.value === '' ? undefined : competitorFilter.value,
    criteria_id: criterionFilter.value === '' ? undefined : criterionFilter.value,
    from: toIso(fromFilter.value),
    to: toIso(toFilter.value),
    replaced: showReplaced.value || undefined,
    deleted: showDeleted.value || undefined,
}))
const hasSelection = computed(() => competitorFilter.value !== '' || criterionFilter.value !== ''
    || fromFilter.value !== '' || toFilter.value !== '')

const {
    items: rows, page, pageSize, totalElements, totalPages, isLoading, error, load, goToPage,
} = usePagedList<ScoringHistoryRowResponse>(
    (params) => apiClient.scoring.history.list(props.competitionId, params, filter.value))
pageSize.value = 50

const loadOptions = async () => {
    const response = await apiClient.scoring.history.filters(props.competitionId)
    if (response.success) options.value = response.data
}

const reload = async () => {
    page.value = 0
    await load()
}
watch(filter, reload)
watch(() => props.refreshKey, () => load())
onMounted(async () => {
    await Promise.all([loadOptions(), load()])
})

const refName = (ref?: HistoryRefResponse) => ref ? (ref.name ?? `#${ref.id}`) + (ref.active ? '' : ' (removed)') : ''
const activeCompetitors = computed(() => options.value.competitors.filter(c => c.active))
const activeCriteria = computed(() => options.value.criteria.filter(c => c.active))
const totalOf = (criterionId?: number) => options.value.criteria.find(c => c.id === criterionId)?.total_points

const formatTime = (iso?: string) =>
    iso ? DateTime.fromISO(iso, { zone: 'utc' }).toLocal().toFormat('dd/MM/yyyy HH:mm:ss') : '—'
const points = (value?: number, total?: number) => total === undefined || total === null ? `${value}` : `${value} / ${total}`

const changed = async () => {
    await Promise.all([load(), loadOptions()])
    emit('changed')
}

// Add score
const addCompetitor = ref<number | ''>('')
const addCriterion = ref<number | ''>('')
const addPoints = ref<number | ''>('')
const addMax = computed(() => addCriterion.value === '' ? undefined : totalOf(addCriterion.value))
const addScore = async () => {
    if (addCompetitor.value === '' || addCriterion.value === '' || addPoints.value === '') {
        showAlert('Choose a competitor and a criterion, and give the points.', 'warning', 6000)
        return
    }
    const response = await apiClient.scoring.history.add(props.competitionId, {
        competitor_id: addCompetitor.value, criteria_id: addCriterion.value, points: Number(addPoints.value),
    })
    if (!response.success) {
        showAlert("Couldn't add the score.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Score added.', 'success')
    addPoints.value = ''
    await changed()
}

// Correct
const correcting = ref<ScoringHistoryRowResponse | null>(null)
const correctPoints = ref<number | ''>('')
const startCorrect = (row: ScoringHistoryRowResponse) => {
    correcting.value = row
    correctPoints.value = row.points
}
const saveCorrection = async () => {
    const row = correcting.value
    if (!row || correctPoints.value === '') return
    const response = await apiClient.scoring.history.correct(props.competitionId, row.id, Number(correctPoints.value))
    if (!response.success) {
        showAlert("Couldn't correct the score.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Score corrected.', 'success')
    correcting.value = null
    await changed()
}

// Delete one
const describeCurrent = (entry?: ScoringHistoryEntryResponse) => entry
    ? `now ${points(entry.points_given, totalOf(entry.criteria_id))}, recorded at ${formatTime(entry.created_at)}`
    : 'now has no score'
const deleteRow = async (row: ScoringHistoryRowResponse) => {
    const effect = row.current
        ? `${row.competitor_name}'s score for ${row.criteria_name} goes back to the score before it, or to no score.`
        : "The current score doesn't change; the chart loses this step."
    if (!confirm(`Delete this score and its corrections?\n\n${effect}\nIt can be restored until the purge.`)) return
    const response = await apiClient.scoring.history.deleteOne(props.competitionId, row.id)
    if (!response.success) {
        showAlert("Couldn't delete the score.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert(`Score deleted. ${row.competitor_name}'s ${row.criteria_name} ${describeCurrent(response.data.now_current)}.`,
        'success', 9000)
    await changed()
}

// Delete all matching
const summary = ref<HistorySummaryResponse | null>(null)
const confirmName = ref('')
const startDeleteMatching = async () => {
    const response = await apiClient.scoring.history.summary(props.competitionId, filter.value)
    if (!response.success) {
        showAlert("Couldn't count the matching scores.\n" + response.error.message, 'danger', 9000)
        return
    }
    summary.value = response.data
    confirmName.value = ''
}
const deleteMatching = async () => {
    if (!summary.value) return
    const response = await apiClient.scoring.history.deleteMatching(props.competitionId, filter.value, summary.value.count)
    if (!response.success) {
        showAlert("Couldn't delete the scores.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert(`${response.data.matched} score(s) deleted, ${response.data.removed.length} row(s) with their corrections.`,
        'success', 9000)
    summary.value = null
    await changed()
}

// Restore
const restoreRow = async (row: ScoringHistoryRowResponse) => {
    const response = await apiClient.scoring.history.restore(props.competitionId, [row.id])
    if (!response.success) {
        showAlert("Couldn't restore the score.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Score restored.', 'success')
    await changed()
}
</script>

<template>
    <div class="pt-3">
        <div class="d-flex align-items-center flex-wrap gap-2 mb-2">
            <h4 class="me-auto mb-0">Score history</h4>
            <router-link :to="`/competition/${competitionId}/score-changes`" class="btn btn-sm btn-outline-secondary">
                Score changes
            </router-link>
        </div>

        <div v-if="published || archived" class="alert alert-secondary py-2 small">
            {{ archived ? 'The competition is archived: its scores are read-only.'
                : 'The scores are published: turn off Publish Scores before correcting or deleting scores.' }}
        </div>

        <!-- Add score -->
        <form v-if="canAdd" class="row g-2 align-items-end border rounded p-2 mb-3" @submit.prevent="addScore">
            <div class="col-md-4">
                <label class="form-label small mb-0" for="add-competitor">Competitor</label>
                <select id="add-competitor" v-model="addCompetitor" class="form-select form-select-sm">
                    <option value="" disabled>Choose…</option>
                    <option v-for="c in activeCompetitors" :key="c.id" :value="c.id">{{ c.name }}</option>
                </select>
            </div>
            <div class="col-md-4">
                <label class="form-label small mb-0" for="add-criterion">Criterion</label>
                <select id="add-criterion" v-model="addCriterion" class="form-select form-select-sm">
                    <option value="" disabled>Choose…</option>
                    <option v-for="c in activeCriteria" :key="c.id" :value="c.id">{{ c.name }}</option>
                </select>
            </div>
            <div class="col-md-2">
                <label class="form-label small mb-0" for="add-points">
                    Points<span v-if="addMax !== undefined && addMax !== null"> (max {{ addMax }})</span>
                </label>
                <input id="add-points" v-model="addPoints" type="number" step="any" min="0" :max="addMax ?? undefined"
                       class="form-control form-control-sm" />
            </div>
            <div class="col-md-2">
                <button type="submit" class="btn btn-sm btn-primary w-100">Add score</button>
            </div>
        </form>

        <!-- Filters -->
        <div class="row g-2 align-items-end mb-2">
            <div class="col-md-3">
                <label class="form-label small mb-0" for="filter-competitor">Competitor</label>
                <select id="filter-competitor" v-model="competitorFilter" class="form-select form-select-sm">
                    <option value="">All</option>
                    <option v-for="c in options.competitors" :key="c.id" :value="c.id">{{ refName(c) }}</option>
                </select>
            </div>
            <div class="col-md-3">
                <label class="form-label small mb-0" for="filter-criterion">Criterion</label>
                <select id="filter-criterion" v-model="criterionFilter" class="form-select form-select-sm">
                    <option value="">All</option>
                    <option v-for="c in options.criteria" :key="c.id" :value="c.id">{{ refName(c) }}</option>
                </select>
            </div>
            <div class="col-md-2">
                <label class="form-label small mb-0" for="filter-from">From</label>
                <input id="filter-from" v-model.lazy="fromFilter" type="datetime-local" step="1" class="form-control form-control-sm" />
            </div>
            <div class="col-md-2">
                <label class="form-label small mb-0" for="filter-to">To</label>
                <input id="filter-to" v-model.lazy="toFilter" type="datetime-local" step="1" class="form-control form-control-sm" />
            </div>
            <div class="col-md-2 small">
                <div class="form-check">
                    <input id="show-replaced" v-model="showReplaced" class="form-check-input" type="checkbox" />
                    <label class="form-check-label" for="show-replaced">Show replaced</label>
                </div>
                <div class="form-check">
                    <input id="show-deleted" v-model="showDeleted" class="form-check-input" type="checkbox" />
                    <label class="form-check-label" for="show-deleted">Show deleted</label>
                </div>
            </div>
        </div>
        <div v-if="canDelete" class="mb-2">
            <button type="button" class="btn btn-sm btn-outline-danger" @click="startDeleteMatching">
                Delete all matching{{ hasSelection ? '' : ' (every score)' }}
            </button>
        </div>

        <!-- Delete all matching: the summary, and the name to type -->
        <div v-if="summary" class="alert alert-danger">
            <div class="fw-semibold">Delete {{ summary.count }} score(s) with their corrections?</div>
            <div class="small">
                Competitors: {{ summary.competitors.map(refName).join(', ') || '—' }}<br />
                Criteria: {{ summary.criteria.map(refName).join(', ') || '—' }}<br />
                From {{ formatTime(summary.first) }} to {{ formatTime(summary.last) }}
            </div>
            <div v-if="running" class="small mt-1">
                The competition is running: scripts and agents may still be sending scores.
            </div>
            <label class="form-label small mt-2 mb-0" for="confirm-name">Type the competition's name to delete</label>
            <input id="confirm-name" v-model="confirmName" class="form-control form-control-sm" autocomplete="off" />
            <div class="mt-2 d-flex gap-2">
                <button type="button" class="btn btn-sm btn-danger" :disabled="confirmName !== competition.name || summary.count === 0"
                        @click="deleteMatching">Delete</button>
                <button type="button" class="btn btn-sm btn-outline-secondary" @click="summary = null">Cancel</button>
            </div>
        </div>

        <!-- Correct -->
        <div v-if="correcting" class="alert alert-info">
            <div class="fw-semibold">
                Correct {{ correcting.competitor_name }}'s score for {{ correcting.criteria_name }},
                recorded at {{ formatTime(correcting.score_time) }}
            </div>
            <div class="small">
                {{ correcting.current
                    ? 'This is the current score: the totals change from its time on.'
                    : 'This is an older score: only the chart\'s step between it and the next score changes.' }}
                The old row stays in the history behind Show replaced.
            </div>
            <div class="d-flex gap-2 align-items-end mt-2">
                <div>
                    <label class="form-label small mb-0" for="correct-points">
                        Points<span v-if="correcting.total_points !== undefined"> (max {{ correcting.total_points }})</span>
                    </label>
                    <input id="correct-points" v-model="correctPoints" type="number" step="any" min="0"
                           :max="correcting.total_points" class="form-control form-control-sm" />
                </div>
                <button type="button" class="btn btn-sm btn-primary" @click="saveCorrection">Save correction</button>
                <button type="button" class="btn btn-sm btn-outline-secondary" @click="correcting = null">Cancel</button>
            </div>
        </div>

        <div v-if="error" class="alert alert-danger">{{ error }}</div>
        <div>
            <DataTable>
                <thead>
                    <tr>
                        <th>Score time</th>
                        <th>Competitor</th>
                        <th>Criterion</th>
                        <th>Points</th>
                        <th>Recorded by</th>
                        <th></th>
                        <th></th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-if="!isLoading && rows.length === 0">
                        <td colspan="7" class="text-center text-muted">No scores.</td>
                    </tr>
                    <tr v-for="row in rows" :key="row.id" :class="{ 'text-muted': row.deleted || row.replaced_by_id }">
                        <td class="text-nowrap">{{ formatTime(row.score_time) }}</td>
                        <td>
                            {{ row.competitor_name }}
                            <span v-if="!row.competitor_enrolled" class="badge text-bg-light border">removed</span>
                        </td>
                        <td>
                            {{ row.criteria_name }}
                            <span v-if="!row.criteria_linked" class="badge text-bg-light border">unlinked</span>
                        </td>
                        <td>{{ points(row.points, row.total_points) }}</td>
                        <td>{{ row.recorded_by ?? '—' }}</td>
                        <td>
                            <span v-if="row.current" class="badge text-bg-success me-1">Current</span>
                            <router-link v-if="row.replaces_id" :to="`/competition/${competitionId}/score-changes`"
                                         class="badge text-bg-info text-decoration-none me-1">Corrected</router-link>
                            <span v-if="row.replaced_by_id" class="badge text-bg-secondary me-1">Replaced</span>
                            <span v-if="row.scoring_check_id" class="badge text-bg-light border me-1">Agent</span>
                            <span v-if="row.outside_competition_time" class="badge text-bg-warning me-1">Outside competition time</span>
                            <span v-if="row.deleted" class="badge text-bg-danger me-1"
                                  :title="`Deleted ${formatTime(row.deleted_at)} by ${row.deleted_by ?? '—'}`">Deleted</span>
                        </td>
                        <td class="text-end text-nowrap">
                            <template v-if="!row.deleted && !row.replaced_by_id">
                                <button v-if="canCorrect" type="button" class="btn btn-sm btn-outline-primary me-1"
                                        @click="startCorrect(row)">Correct</button>
                                <button v-if="canDelete" type="button" class="btn btn-sm btn-outline-danger"
                                        @click="deleteRow(row)">Delete</button>
                            </template>
                            <button v-if="row.deleted && canDelete && !row.replaced_by_id" type="button"
                                    class="btn btn-sm btn-outline-success" @click="restoreRow(row)">Restore</button>
                        </td>
                    </tr>
                </tbody>
            </DataTable>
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
