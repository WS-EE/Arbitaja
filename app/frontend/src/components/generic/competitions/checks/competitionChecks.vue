<script setup lang="ts">
import type { PermissionKey } from '@/utils/permissions'
import { formatDateTimeSeconds } from '@/utils/format'
import DataTable from '@/components/generic/table/DataTable.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import type {
    CheckRunEntry,
    CheckRunsResponse,
    CompetitionResponse,
    CompetitorVariablesResponse,
    RecordedScore,
    ScoreHoldEntry,
    ScoringCheckResponse,
} from '@/services/api'
import { useUserStore } from '@/stores/userStore'

/**
 * The Checks tab (spec 0023), shown with VIEW_SCORING_CHECKS in the competition: competitors × checks with
 * each latest run and, for viewers with VIEW_SCORING_HISTORY, the recorded score, which can differ from what the
 * agent measured (held, published, closed; spec 0035). A cell opens the run, whose output is shown as plain text only (it comes from competitors'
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
const can = (key: PermissionKey) => userStore.hasPrivilege(key, props.competitionId)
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
// Null when the viewer may not see scores (no VIEW_SCORING_HISTORY): then cells show the run only.
const scoreOf = (criterionId: number, competitorId: number): RecordedScore | undefined =>
    status.value?.scores?.find(s => s.criterion_id === criterionId && s.competitor_id === competitorId)
const showsScores = computed(() => !!status.value?.scores)
/** The run's points when they differ from the recorded score, for the muted "agent:" note. */
const agentDiffers = (check: ScoringCheckResponse, competitorId: number) => {
    const run = runOf(check.id, competitorId)
    const score = scoreOf(check.criterion_id, competitorId)
    return run?.points != null && (!score || score.points !== run.points)
}
const missingOf = (checkId: number, competitorId: number) =>
    status.value?.unfilled.find(u => u.check_id === checkId && u.competitor_id === competitorId)?.missing_variables

const outcomeClass: Record<string, string> = { pass: 'text-bg-success', fail: 'text-bg-danger', error: 'text-bg-warning' }

// Agents that haven't polled for two minutes, while agent scoring is open.
const silentAgents = computed(() => (status.value?.agents ?? []).filter(agent => agent.enabled
    && (!agent.last_seen_at || now.value - new Date(agent.last_seen_at).getTime() > 2 * 60 * 1000)))
const ended = computed(() => !!props.competition.end_time && new Date(props.competition.end_time).getTime() < now.value)
const scoringOpen = computed(() => !status.value?.agent_scoring_closed_at)

// The opened run
const opened = ref<{ check: ScoringCheckResponse; competitor: CompetitorVariablesResponse } | null>(null)
const pointsInput = ref<number | ''>('')
const reasonInput = ref('')
// The run on screen stays put while auto refresh loads newer ones: the judge decides from what they read, and
// Set points sends that run's id, so the backend refuses (409) if a newer run arrived meanwhile (spec 0035).
const shownRun = ref<CheckRunEntry | undefined>(undefined)
const openCell = (check: ScoringCheckResponse, competitor: CompetitorVariablesResponse) => {
    opened.value = { check, competitor }
    shownRun.value = runOf(check.id, competitor.competitor_id)
    // The score that counts, not what the agent measured; empty when there is none.
    pointsInput.value = scoreOf(check.criterion_id, competitor.competitor_id)?.points ?? ''
    reasonInput.value = ''
}
const latestRun = computed(() => opened.value ? runOf(opened.value.check.id, opened.value.competitor.competitor_id) : undefined)
const newerRunArrived = computed(() => !!latestRun.value && latestRun.value.run_id !== shownRun.value?.run_id)
const showLatestRun = () => { shownRun.value = latestRun.value }
const openedHold = computed(() => opened.value ? holdOf(opened.value.check.criterion_id, opened.value.competitor.competitor_id) : undefined)
const openedScore = computed(() => opened.value ? scoreOf(opened.value.check.criterion_id, opened.value.competitor.competitor_id) : undefined)

const setPoints = async () => {
    // Points decided without looking at the latest run: with no run on screen no run_id goes out, and the
    // backend's 409 can't fire, so the client refuses instead.
    if (!opened.value || pointsInput.value === '' || newerRunArrived.value) return
    const { check, competitor } = opened.value
    // The run on screen: the score keeps its output, and a newer run makes this a 409 (spec 0035).
    const response = await apiClient.scoring.checks.setPoints(props.competitionId, competitor.competitor_id,
        check.criterion_id, Number(pointsInput.value), shownRun.value?.run_id, reasonInput.value.trim() || undefined)
    if (!response.success) {
        showAlert("Couldn't set the points.\n" + response.error.message, 'danger', 9000)
        // A 409 means a newer run arrived: load it, so the panel offers it at once.
        await loadRuns()
        return
    }
    showAlert('Points set. The agent leaves this criterion alone until it is released.', 'success', 6000)
    reasonInput.value = ''
    await loadRuns()
    showLatestRun()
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
    showLatestRun()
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
            Agent scoring was closed {{ formatDateTimeSeconds(status.agent_scoring_closed_at) }}.
        </div>
        <div v-for="agent in silentAgents" :key="agent.id" class="alert alert-warning py-2 small">
            Agent {{ agent.name }} hasn't polled {{ agent.last_seen_at ? 'since ' + formatDateTimeSeconds(agent.last_seen_at) : 'yet' }}.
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
                            <div v-if="showsScores">
                                <span v-if="scoreOf(check.criterion_id, competitor.competitor_id)" class="fw-semibold"
                                      :title="'Recorded by ' + (scoreOf(check.criterion_id, competitor.competitor_id)!.recorded_by ?? 'unknown')">
                                    {{ scoreOf(check.criterion_id, competitor.competitor_id)!.points }}<span
                                        v-if="criterionTotals[check.criterion_id] !== undefined"> / {{ criterionTotals[check.criterion_id] }}</span>
                                </span>
                                <span v-else class="text-muted">no score</span>
                            </div>
                            <template v-if="runOf(check.id, competitor.competitor_id)">
                                <span class="badge" :class="outcomeClass[runOf(check.id, competitor.competitor_id)!.outcome]">
                                    {{ runOf(check.id, competitor.competitor_id)!.outcome }}
                                </span>
                                <template v-if="!showsScores">{{ runOf(check.id, competitor.competitor_id)!.points ?? '' }}</template>
                                <span v-else-if="agentDiffers(check, competitor.competitor_id)" class="text-muted">
                                    agent: {{ runOf(check.id, competitor.competitor_id)!.points }}
                                </span>
                                <span class="text-muted">{{ formatDateTimeSeconds(runOf(check.id, competitor.competitor_id)!.received_at) }}</span>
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
                <div v-if="showsScores" class="small mb-1">
                    <template v-if="openedScore">
                        Score: {{ openedScore.points }} points, set by {{ openedScore.recorded_by ?? 'unknown' }}<span v-if="openedHold"> (held)</span>
                    </template>
                    <span v-else class="text-muted">Score: none yet</span>
                </div>
                <div v-if="shownRun" class="small mb-2">
                    {{ newerRunArrived ? 'Run' : 'Latest run' }}: {{ shownRun.outcome }}, {{ shownRun.points ?? 'no' }} points, started {{ formatDateTimeSeconds(shownRun.started_at) }},
                    {{ shownRun.duration_ms ?? '?' }} ms
                </div>
                <div v-else class="small text-muted mb-2">No run yet.</div>
                <div v-if="newerRunArrived" class="alert alert-info py-1 px-2 small d-flex align-items-center gap-2 mb-2">
                    <span v-if="shownRun" class="me-auto">A newer run arrived. Setting points from this one is refused until you look at it.</span>
                    <span v-else class="me-auto">A run arrived. Look at it before setting points.</span>
                    <button type="button" class="btn btn-sm btn-outline-primary" @click="showLatestRun">{{ shownRun ? 'Show the newer run' : 'Show the run' }}</button>
                </div>
                <div v-if="openedHold" class="small text-warning-emphasis mb-2">
                    Held by {{ openedHold.held_by ?? 'a judge' }} since {{ formatDateTimeSeconds(openedHold.held_at) }}: the agent's outcomes record nothing here.
                </div>
                <template v-if="shownRun">
                    <div class="fw-semibold small">Standard output</div>
                    <pre class="border rounded p-2 small bg-body-tertiary run-output">{{ shownRun.stdout || '(empty)' }}</pre>
                    <div class="fw-semibold small">Standard error</div>
                    <pre class="border rounded p-2 small bg-body-tertiary run-output">{{ shownRun.stderr || '(empty)' }}</pre>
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
                    <div class="flex-grow-1">
                        <label class="form-label small mb-0" for="set-points-reason">Reason (optional)</label>
                        <input id="set-points-reason" v-model="reasonInput" type="text" maxlength="500"
                               class="form-control form-control-sm" />
                    </div>
                    <button type="button" class="btn btn-sm btn-primary" :disabled="newerRunArrived" @click="setPoints">Set points</button>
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
