<script setup lang="ts">
import DataTable from '@/components/generic/table/DataTable.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { DateTime } from 'luxon'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import type {
    CheckRunEntry,
    CheckRunsResponse,
    CompetitionResponse,
    CompetitorVariablesResponse,
    ScoreHoldEntry,
    ScoringCheckResponse,
} from '@/services/api'
import { useUserStore } from '@/stores/userStore'

/**
 * The Checks tab (spec 0023), shown with VIEW_SCORING_CHECKS in the competition: competitors × checks with
 * each latest run. A cell opens the run, whose output is shown as plain text only (it comes from competitors'
 * machines, decisions/0006.*). Set points and Release need RECORD_SCORING_RESULTS in the competition. Setting up
 * checks and agents is on the competition admin page (spec 0030), linked here with ACCESS_COMPETITION_ADMIN.
 */
const props = defineProps<{
    competitionId: number
    competition: CompetitionResponse
    refreshKey: number
}>()
const emit = defineEmits<{ (e: 'changed'): void }>()

const userStore = useUserStore()
const can = (key: string) => userStore.hasPrivilege(key, props.competitionId)
const canSetPoints = computed(() => can('RECORD_SCORING_RESULTS'))

const status = ref<CheckRunsResponse | null>(null)
const checks = ref<ScoringCheckResponse[]>([])
const competitors = ref<CompetitorVariablesResponse[]>([])
const criterionNames = ref<Record<number, string>>({})
const criterionTotals = ref<Record<number, number | undefined>>({})
const now = ref(Date.now())

const loadSetup = async () => {
    const [checksResponse, competitorsResponse, filters] = await Promise.all([
        apiClient.scoring.checks.list(props.competitionId),
        apiClient.scoring.checks.variables(props.competitionId),
        apiClient.scoring.history.filters(props.competitionId),
    ])
    if (checksResponse.success) checks.value = checksResponse.data
    if (competitorsResponse.success) competitors.value = competitorsResponse.data
    // The criterion names come from the history filters (VIEW_SCORING_HISTORY); without them, ids.
    if (filters.success) {
        criterionNames.value = Object.fromEntries(filters.data.criteria.map(c => [c.id, c.name ?? `#${c.id}`]))
        criterionTotals.value = Object.fromEntries(filters.data.criteria.map(c => [c.id, c.total_points]))
    }
}

let failed = false
const loadRuns = async () => {
    const response = await apiClient.scoring.checks.runs(props.competitionId)
    now.value = Date.now()
    if (!response.success) {
        if (!failed) showAlert("Couldn't load the check runs.\n" + response.error.message, 'warning', 9000)
        failed = true
        return
    }
    failed = false
    status.value = response.data
}

const reloadAll = async () => {
    await Promise.all([loadSetup(), loadRuns()])
}
onMounted(reloadAll)
watch(() => props.refreshKey, loadRuns)

const criterionName = (id: number) => criterionNames.value[id] ?? `criterion #${id}`
const runOf = (checkId: number, competitorId: number): CheckRunEntry | undefined =>
    status.value?.runs.find(r => r.check_id === checkId && r.competitor_id === competitorId)
const holdOf = (criterionId: number, competitorId: number): ScoreHoldEntry | undefined =>
    status.value?.holds.find(h => h.criterion_id === criterionId && h.competitor_id === competitorId)
const missingOf = (checkId: number, competitorId: number) =>
    status.value?.unfilled.find(u => u.check_id === checkId && u.competitor_id === competitorId)?.missing_variables

const formatTime = (iso?: string) =>
    iso ? DateTime.fromISO(iso, { zone: 'utc' }).toLocal().toFormat('dd/MM HH:mm:ss') : '—'
const outcomeClass: Record<string, string> = { pass: 'text-bg-success', fail: 'text-bg-danger', error: 'text-bg-warning' }

// Agents that haven't polled for two minutes, while agent scoring is open.
const silentAgents = computed(() => (status.value?.agents ?? []).filter(agent => agent.enabled
    && (!agent.last_seen_at || now.value - new Date(agent.last_seen_at).getTime() > 2 * 60 * 1000)))
const ended = computed(() => !!props.competition.end_time && new Date(props.competition.end_time).getTime() < now.value)
const scoringOpen = computed(() => !status.value?.agent_scoring_closed_at)

// The opened run
const opened = ref<{ check: ScoringCheckResponse; competitor: CompetitorVariablesResponse } | null>(null)
const pointsInput = ref<number | ''>('')
const openCell = (check: ScoringCheckResponse, competitor: CompetitorVariablesResponse) => {
    opened.value = { check, competitor }
    pointsInput.value = runOf(check.id, competitor.competitor_id)?.points ?? ''
}
const openedRun = computed(() => opened.value ? runOf(opened.value.check.id, opened.value.competitor.competitor_id) : undefined)
const openedHold = computed(() => opened.value ? holdOf(opened.value.check.criterion_id, opened.value.competitor.competitor_id) : undefined)

const setPoints = async () => {
    if (!opened.value || pointsInput.value === '') return
    const { check, competitor } = opened.value
    const response = await apiClient.scoring.checks.setPoints(props.competitionId, competitor.competitor_id,
        check.criterion_id, Number(pointsInput.value))
    if (!response.success) {
        showAlert("Couldn't set the points.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Points set. The agent leaves this criterion alone until it is released.', 'success', 6000)
    await loadRuns()
    emit('changed')
}

const release = async () => {
    if (!opened.value) return
    const { check, competitor } = opened.value
    const response = await apiClient.scoring.checks.release(props.competitionId, competitor.competitor_id, check.criterion_id)
    if (!response.success) {
        showAlert("Couldn't release the criterion.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert(response.data.recorded
        ? `Released: the latest run's ${response.data.recorded.points_given} points count now.`
        : 'Released to the agent.', 'success', 6000)
    await loadRuns()
    emit('changed')
}
</script>

<template>
    <div class="pt-3">
        <div class="d-flex align-items-center flex-wrap gap-2 mb-2">
            <h4 class="me-auto mb-0">Checks</h4>
            <RouterLink v-if="can('ACCESS_COMPETITION_ADMIN')" class="btn btn-sm btn-outline-secondary"
                        :to="{ path: `/competition-admin/${competitionId}`, query: { tab: 'agents' } }"><i class="bi bi-gear"></i> Set up checks and agents</RouterLink>
        </div>

        <div v-if="status && ended && scoringOpen && can('MANAGE_SCORING_AGENTS')" class="alert alert-warning py-2 small">
            The end time has passed and agent scoring is still open. Close it on the competition admin page (Agents) once the final marking is done.
        </div>
        <div v-if="status && !status.agent_scores_record && scoringOpen" class="alert alert-secondary py-2 small">
            Agent outcomes are stored but record no scores now (not started yet, or the scores are published).
        </div>
        <div v-if="status?.agent_scoring_closed_at" class="alert alert-secondary py-2 small">
            Agent scoring was closed {{ formatTime(status.agent_scoring_closed_at) }}.
        </div>
        <div v-for="agent in silentAgents" :key="agent.id" class="alert alert-warning py-2 small">
            Agent {{ agent.name }} hasn't polled {{ agent.last_seen_at ? 'since ' + formatTime(agent.last_seen_at) : 'yet' }}.
        </div>

        <div v-if="checks.length === 0" class="text-muted">No checks yet.</div>
        <div v-else>
            <DataTable small bordered>
                <thead>
                    <tr>
                        <th>Competitor</th>
                        <th v-for="check in checks" :key="check.id" class="small">{{ criterionName(check.criterion_id) }}</th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="competitor in competitors" :key="competitor.competitor_id">
                        <td>{{ competitor.display_name ?? '#' + competitor.competitor_id }}</td>
                        <td v-for="check in checks" :key="check.id" role="button" class="small"
                            :class="{ 'table-active': opened?.check.id === check.id && opened?.competitor.competitor_id === competitor.competitor_id }"
                            @click="openCell(check, competitor)">
                            <template v-if="runOf(check.id, competitor.competitor_id)">
                                <span class="badge" :class="outcomeClass[runOf(check.id, competitor.competitor_id)!.outcome]">
                                    {{ runOf(check.id, competitor.competitor_id)!.outcome }}
                                </span>
                                {{ runOf(check.id, competitor.competitor_id)!.points ?? '' }}
                                <span class="text-muted">{{ formatTime(runOf(check.id, competitor.competitor_id)!.received_at) }}</span>
                            </template>
                            <span v-else-if="missingOf(check.id, competitor.competitor_id)" class="text-danger">
                                missing {{ missingOf(check.id, competitor.competitor_id)!.join(', ') }}
                            </span>
                            <span v-else class="text-muted">no run</span>
                            <div v-if="holdOf(check.criterion_id, competitor.competitor_id)" class="text-warning-emphasis">
                                held by {{ holdOf(check.criterion_id, competitor.competitor_id)!.held_by ?? 'a judge' }}
                            </div>
                        </td>
                    </tr>
                </tbody>
            </DataTable>
        </div>

        <!-- The opened run: output as plain text only -->
        <div v-if="opened" class="card mb-3">
            <div class="card-body">
                <div class="d-flex align-items-center mb-2">
                    <h5 class="me-auto mb-0">
                        {{ opened.competitor.display_name }} · {{ criterionName(opened.check.criterion_id) }}
                    </h5>
                    <button type="button" class="btn-close" aria-label="Close" @click="opened = null"></button>
                </div>
                <div v-if="openedRun" class="small mb-2">
                    {{ openedRun.outcome }}, {{ openedRun.points ?? 'no' }} points, started {{ formatTime(openedRun.started_at) }},
                    {{ openedRun.duration_ms ?? '?' }} ms
                </div>
                <div v-else class="small text-muted mb-2">No run yet.</div>
                <div v-if="openedHold" class="small text-warning-emphasis mb-2">
                    Held by {{ openedHold.held_by ?? 'a judge' }} since {{ formatTime(openedHold.held_at) }}: the agent's outcomes record nothing here.
                </div>
                <template v-if="openedRun">
                    <div class="fw-semibold small">Standard output</div>
                    <pre class="border rounded p-2 small bg-body-tertiary run-output">{{ openedRun.stdout || '(empty)' }}</pre>
                    <div class="fw-semibold small">Standard error</div>
                    <pre class="border rounded p-2 small bg-body-tertiary run-output">{{ openedRun.stderr || '(empty)' }}</pre>
                </template>
                <div v-if="canSetPoints" class="d-flex flex-wrap gap-2 align-items-end">
                    <div>
                        <label class="form-label small mb-0" for="set-points">
                            Points<span v-if="criterionTotals[opened.check.criterion_id] !== undefined">
                                (0 to {{ criterionTotals[opened.check.criterion_id] }})</span>
                        </label>
                        <input id="set-points" v-model="pointsInput" type="number" step="any" min="0"
                               :max="criterionTotals[opened.check.criterion_id]" class="form-control form-control-sm" />
                    </div>
                    <button type="button" class="btn btn-sm btn-primary" @click="setPoints">Set points</button>
                    <button v-if="openedHold" type="button" class="btn btn-sm btn-outline-secondary" @click="release">
                        Release to agent
                    </button>
                </div>
            </div>
        </div>

    </div>
</template>

<style scoped>
/* Output can be long or have long lines: keep it in its box. */
.run-output {
    max-height: 20rem;
    overflow: auto;
    white-space: pre-wrap;
    word-break: break-word;
}
</style>
