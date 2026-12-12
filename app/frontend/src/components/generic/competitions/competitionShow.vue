<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { computed, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { DateTime } from 'luxon';
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import { apiClient, CompetitionResponse, CompetitorDashboardResponse } from '@/services/api'
import { useAutoRefresh } from '@/composables/useAutoRefresh'
import { useUserStore } from '@/stores/userStore'

import competitionChartResults from './competitionChartResults.vue';
import competitionResultTabel from './competitionResultTabel.vue';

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
const showCriteriaDetails = computed(() =>
    userStore.hasPrivilege('VIEW_SCORING_RESULTS', competitionId.value) &&
    (competition.value.publish_scores === true || userStore.hasPrivilege('VIEW_UNPUBLISHED_RESULTS', competitionId.value))
)

// Competition times come from the API in UTC; show them in the viewer's time zone.
const formatTime = (iso?: string) =>
    iso ? DateTime.fromISO(iso, { zone: "utc" }).toLocal().toFormat("dd/MM/yyyy HH:mm") : '—'
const startTime = computed(() => formatTime(competition.value.start_time))
const endTime = computed(() => formatTime(competition.value.end_time))

const getCompetition = async () => {
    const response = await apiClient.competitions.details(competitionId.value)
    if (!response.success) {
        showAlert('Couldn\'t load the competition.\nError: ' + response.error.message, 'danger', 9000)
        return
    }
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
    results.value = response.data.competitors ?? []
    resultsVersion.value++
}

const load = async () => {
    isLoading.value = true
    await Promise.all([getCompetition(), getResults()])
    isLoading.value = false
}

// Reload when navigating to another competition (the component is reused for the same route).
watch(competitionId, load, { immediate: true })

useAutoRefresh(getResults, autoRefreshInterval, autoRefreshEnabled)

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
                <h3 class="col pt-2 rounded">Results:</h3>
                <competitionChartResults :results="results" :start-time="competition.start_time" :end-time="competition.end_time" />
            </div>
        </div>
        <div class="row">
            <competitionResultTabel
                :results="results"
                :competition-id="competitionId"
                :show-details="showCriteriaDetails"
                :refresh-key="resultsVersion"
            />
        </div>
    </div>
</template>