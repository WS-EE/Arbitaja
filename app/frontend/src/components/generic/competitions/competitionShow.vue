<script setup lang="ts">
import { formatDate, formatDateTime } from '@/utils/format'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { computed, defineAsyncComponent, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { useFullscreen } from '@vueuse/core';
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import { apiClient, CompetitionResponse, CompetitorDashboardResponse } from '@/services/api'
import { useAutoRefresh } from '@/composables/useAutoRefresh'
import { useUserStore } from '@/stores/userStore'

import competitionChartResults from './competitionChartResults.vue';
import competitionResultTabel from './competitionResultTabel.vue';

// Score history and Checks are only for some users, so they load when opened (specs 0023, 0024).
const competitionScoreHistory = defineAsyncComponent(() => import('./competitionScoreHistory.vue'))
const competitionChecks = defineAsyncComponent(() => import('./checks/competitionChecks.vue'))

const route = useRoute();
const userStore = useUserStore();
const competitionId = computed(() => Number(route.params.id))

// Auto refresh settings
const autoRefreshEnabled = ref(true)
const autoRefreshInterval = ref(30000)

const autoRefreshOptions = [
    { timeout: 5000, name: "5sec" },
    { timeout: 10000, name: "10sec" },
    { timeout: 15000, name: "15sec" },
    { timeout: 30000, name: "30sec" },
    { timeout: 60000, name: "60sec" }
]

const autoRefreshName = computed(() =>
    autoRefreshOptions.find(p => p.timeout === autoRefreshInterval.value)?.name ?? 'Not Set'
)

const competition = ref<CompetitionResponse>({} as CompetitionResponse);
const results = ref<CompetitorDashboardResponse[]>([]);
const isLoading = ref<boolean>(true)
// Goes up after every successful results load, so open per-criterion rows reload with the chart.
const resultsVersion = ref(0)

// The per-criterion endpoints need VIEW_SCORING_RESULTS, and until scores are published also
// VIEW_UNPUBLISHED_RESULTS (docs/admin/running-a-competition.md), so only offer the details when they will load.
// Both are checked in this competition: a judge's role counts only here, and a competitor never sees
// unpublished results of their own competition.
const canSeeResults = computed(() => userStore.hasPrivilege('VIEW_SCORING_RESULTS', competitionId.value))
const canSeeUnpublished = computed(() => userStore.hasPrivilege('VIEW_UNPUBLISHED_RESULTS', competitionId.value))
const showCriteriaDetails = computed(() =>
    canSeeResults.value && (competition.value.publish_scores === true || canSeeUnpublished.value)
)

// Competition times come from the API in UTC; show them in the viewer's time zone.
const startTime = computed(() => formatDateTime(competition.value.start_time))
const endTime = computed(() => formatDateTime(competition.value.end_time))

const canSeeHistory = computed(() => userStore.hasPrivilege('VIEW_SCORING_HISTORY', competitionId.value))
const canSeeChecks = computed(() => userStore.hasPrivilege('VIEW_SCORING_CHECKS', competitionId.value))
// '' shows no tab; the tab buttons open and close them.
const tab = ref<'' | 'history' | 'checks'>('')
// Either pane can hold data from the other permission (check output in history,
// recorded scores in Checks). Unmount it and discard its in-flight loads on a switch.
watch([competitionId, canSeeHistory, canSeeChecks], () => {
    tab.value = ''
})

// A score, a correction, a delete or a release changes the results: reload them.
const onScoresChanged = () => { getResults() }

// Auto refresh reloads the competition too: publishing or archiving elsewhere changes which score buttons apply.
let competitionRequest = 0
let lastCompetitionFailed = false
const getCompetition = async () => {
    const request = ++competitionRequest
    const response = await apiClient.competitions.details(competitionId.value)
    // A newer request has been sent meanwhile (a slow refresh, or another competition).
    if (request !== competitionRequest) return
    if (!response.success) {
        if (!lastCompetitionFailed) {
            showAlert('Couldn\'t load the competition.\n' + response.error.message, 'danger', 9000)
        }
        lastCompetitionFailed = true
        return
    }
    lastCompetitionFailed = false
    competition.value = response.data
}

// The chart and the results table share these results, so they are fetched once here.
let lastResultsFailed = false
let resultsRequest = 0
const getResults = async () => {
    const request = ++resultsRequest
    const response = await apiClient.scoring.dashboard.history(competitionId.value)
    if (request !== resultsRequest) return // a newer request has been sent meanwhile
    if (!response.success) {
        // Auto refresh keeps retrying; only alert on the first failure in a row.
        if (!lastResultsFailed) {
            showAlert('Couldn\'t load the results.\nError: ' + response.error.message, 'warning', 9000)
        }
        lastResultsFailed = true
        return
    }
    lastResultsFailed = false
    // Use the same public label in the table, legend and tooltip when competitors share a name.
    const competitors = response.data.competitors ?? []
    const counts = new Map<string, number>()
    for (const { name } of competitors) counts.set(name, (counts.get(name) ?? 0) + 1)
    results.value = competitors.map(c => counts.get(c.name) === 1
        ? c : { ...c, name: `${c.name} (#${c.competitor_id})` })
    resultsVersion.value++
}

// Published and unpublished dashboards can return different data for the same competition.
watch([competitionId, canSeeResults, canSeeUnpublished], async (_, __, onCleanup) => {
    let current = true
    onCleanup(() => { current = false })
    isLoading.value = true
    // Drop the previous view's data even if the new requests fail.
    results.value = []
    competition.value = {} as CompetitionResponse
    lastCompetitionFailed = lastResultsFailed = false
    await Promise.all([getCompetition(), getResults()])
    if (current) isLoading.value = false
}, { immediate: true })

const refresh = () => Promise.all([getCompetition(), getResults()])
useAutoRefresh(refresh, autoRefreshInterval, autoRefreshEnabled)

// Full screen for the chart or the table, for example on a projector at the venue (spec 0008).
// Only the chosen card fills the screen, so the auto-refresh controls are hidden while refresh
// keeps running with the settings chosen before.
const chartCard = ref<HTMLElement | null>(null)
const tableCard = ref<HTMLElement | null>(null)
const chartFullscreen = useFullscreen(chartCard)
const tableFullscreen = useFullscreen(tableCard)

</script>

<template>

    <!-- Show loader when data not ready -->
    <div v-if="isLoading" class="position-absolute top-50 start-50">
        <PulseLoader />
    </div>
    <!-- Main content-->
    <div v-else class="container">
        <!-- Show competition data -->
        <div class="row" >
            <h1 class="text-center border border-2 rounded mt-2">{{ competition.name }}</h1>
        </div>
        <!-- Archive, Unarchive and Delete are on the competition admin page's Details tab (spec 0030). -->
        <div v-if="competition.archived_at" class="mb-2">
            <span class="badge text-bg-secondary">Archived {{ formatDate(competition.archived_at) }}</span>
        </div>
        <!-- Show basic data about competitions -->
        <div class="row">
            <div class="col-md-2 col-sm-12">
                <div class="border rounded">
                    <div class="p-2">
                        <p class="pt-2">ID: {{ competition.id }}</p>
                        <p>Organizer: {{ competition.organizer?.full_name }}</p>
                        <p>Start Time: {{ startTime }}</p>
                        <p>End Time: {{ endTime }}</p>
                    </div>
                </div>
                <div class="pt-2">
                    <div class="form-check form-switch">
                        <input 
                            class="form-check-input" 
                            type="checkbox" 
                            role="switch" 
                            id="flexSwitchCheckDefault" 
                            v-model="autoRefreshEnabled"
                        >
                        <label class="form-check-label" for="flexSwitchCheckDefault">Auto Refresh</label>
                    </div>
                    <div class="btn-group pt-2">
                        <button
                            class="btn btn-outline-dark dropdown-toggle"
                            type="button"
                            id="triggerId"
                            data-bs-toggle="dropdown"
                            aria-haspopup="true"
                            aria-expanded="false"
                        >
                            {{ autoRefreshName }}
                        </button>
                        <ul class="dropdown-menu" aria-labelledby="triggerId">
                            <li v-for="option in autoRefreshOptions" :key="option.timeout">
                                <button
                                    type="button"
                                    class="dropdown-item"
                                    :class="{ active: option.timeout === autoRefreshInterval }"
                                    @click="autoRefreshInterval = option.timeout"
                                >
                                    {{ option.name }}
                                </button>
                            </li>
                        </ul>
                    </div>
                    
                </div>
            </div>
            <!-- Show data about competitions -->
            <div class="col-sm-12 col-md-10">
                <div
                    ref="chartCard"
                    class="bg-body"
                    :class="{ 'fullscreen-card p-4': chartFullscreen.isFullscreen.value }"
                >
                    <div class="d-flex align-items-center pt-2">
                        <h3 class="me-auto mb-0" :class="{ 'display-6': chartFullscreen.isFullscreen.value }">
                            {{ chartFullscreen.isFullscreen.value ? competition.name : 'Results:' }}
                        </h3>
                        <button
                            v-if="chartFullscreen.isSupported.value"
                            type="button"
                            class="btn btn-sm btn-outline-secondary"
                            :aria-label="chartFullscreen.isFullscreen.value ? 'Exit full screen' : 'Show the chart full screen'"
                            :title="chartFullscreen.isFullscreen.value ? 'Exit full screen (Esc)' : 'Full screen'"
                            @click="chartFullscreen.toggle()"
                        >
                            <i class="bi" :class="chartFullscreen.isFullscreen.value ? 'bi-fullscreen-exit' : 'bi-arrows-fullscreen'"></i>
                        </button>
                    </div>
                    <competitionChartResults
                        :results="results"
                        :start-time="competition.start_time"
                        :end-time="competition.end_time"
                        :large="chartFullscreen.isFullscreen.value"
                    />
                </div>
            </div>
        </div>
        <div class="row">
            <div
                ref="tableCard"
                class="bg-body"
                :class="{ 'fullscreen-card p-4 fs-3': tableFullscreen.isFullscreen.value }"
            >
                <div class="d-flex align-items-center pt-3">
                    <h3 v-if="tableFullscreen.isFullscreen.value" class="me-auto mb-0 display-6">{{ competition.name }}</h3>
                    <button
                        v-if="tableFullscreen.isSupported.value"
                        type="button"
                        class="btn btn-sm btn-outline-secondary ms-auto"
                        :aria-label="tableFullscreen.isFullscreen.value ? 'Exit full screen' : 'Show the table full screen'"
                        :title="tableFullscreen.isFullscreen.value ? 'Exit full screen (Esc)' : 'Full screen'"
                        @click="tableFullscreen.toggle()"
                    >
                        <i class="bi" :class="tableFullscreen.isFullscreen.value ? 'bi-fullscreen-exit' : 'bi-arrows-fullscreen'"></i>
                    </button>
                </div>
                <competitionResultTabel
                    :results="results"
                    :competition-id="competitionId"
                    :show-details="showCriteriaDetails"
                    :refresh-key="resultsVersion"
                />
            </div>
        </div>
        <div v-if="canSeeHistory || canSeeChecks" class="row mt-4 mb-4">
            <ul class="nav nav-tabs">
                <li v-if="canSeeHistory" class="nav-item">
                    <button type="button" class="nav-link" :class="{ active: tab === 'history' }"
                            @click="tab = tab === 'history' ? '' : 'history'">Score history</button>
                </li>
                <li v-if="canSeeChecks" class="nav-item">
                    <button type="button" class="nav-link" :class="{ active: tab === 'checks' }"
                            @click="tab = tab === 'checks' ? '' : 'checks'">Checks</button>
                </li>
            </ul>
            <div class="pt-3">
                <competitionScoreHistory
                    v-if="canSeeHistory && tab === 'history'"
                    :competition-id="competitionId"
                    :competition="competition"
                    :refresh-key="resultsVersion"
                    @changed="onScoresChanged"
                />
                <competitionChecks
                    v-if="canSeeChecks && tab === 'checks'"
                    :competition-id="competitionId"
                    :competition="competition"
                    :refresh-key="resultsVersion"
                    @changed="onScoresChanged"
                />
            </div>
        </div>
    </div>
</template>

<style scoped>
/* A card shown full screen fills the screen and scrolls if its content is taller. */
.fullscreen-card {
    width: 100vw;
    height: 100vh;
    overflow-y: auto;
}
</style>
