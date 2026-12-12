<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { onMounted, ref, computed } from 'vue';
import { RouterLink } from 'vue-router';
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import { useIntervalFn, useNow } from '@vueuse/core';
import { DateTime } from 'luxon';
import { apiClient, CompetitionResponse } from '@/services/api'

const competitions = ref<CompetitionResponse[]>([]);
const isLoading = ref(true)
const searchQuery = ref('');

// Re-evaluated every minute, so competitions move from upcoming to ongoing to finished
// without a page reload.
const now = useNow({ scheduler: (tick) => useIntervalFn(tick, 60_000) })

const toMillis = (iso?: string) => (iso ? DateTime.fromISO(iso).toMillis() : undefined)

const matchesSearch = (competition: CompetitionResponse): boolean => {
    const q = searchQuery.value.trim().toLowerCase();
    return !q || (competition.name?.toLowerCase().includes(q) ?? false);
};

const byName = (a: CompetitionResponse, b: CompetitionResponse) => (a.name ?? '').localeCompare(b.name ?? '')

const sections = computed(() => {
    const current = now.value.getTime()
    const ongoing: CompetitionResponse[] = []
    const upcoming: CompetitionResponse[] = []
    const finished: CompetitionResponse[] = []

    for (const competition of competitions.value.filter(matchesSearch)) {
        const start = toMillis(competition.start_time)
        const end = toMillis(competition.end_time)
        if (start === undefined || end === undefined) continue
        if (start > current) upcoming.push(competition)
        else if (end >= current) ongoing.push(competition)
        else finished.push(competition)
    }

    return [
        { title: 'Ongoing Competitions', items: ongoing.sort(byName) },
        { title: 'Upcoming Competitions', items: upcoming.sort(byName) },
        { title: 'Finished Competitions', items: finished.sort(byName) },
    ].filter(section => section.items.length > 0)
});

const formatTime = (iso?: string) => (iso ? DateTime.fromISO(iso).toFormat("dd MMM yyyy - HH:mm") : '—')

const getAllCompetitions = async () => {
    const response = await apiClient.competitions.list({ size: 500 })
    if (!response.success) {
        showAlert('Couldn\'t get data for competitions.\nError: ' + response.error.message, 'danger', 9000)
        return
    }
    competitions.value = response.data.content
}

onMounted(async () => {
    await getAllCompetitions();
    isLoading.value = false
})

</script>

<template>

    <div v-if="isLoading" class="position-absolute top-50 start-50">
        <PulseLoader />
    </div>

    <!-- Main content-->
    <div class="container" v-else>
        <div class="mb-3 mt-2">
            <input
                v-model="searchQuery"
                type="text"
                class="form-control"
                placeholder="Search competitions..."
            />
        </div>
        <div v-for="(section, index) in sections" :key="section.title" class="row" :class="index === 0 ? 'pt-3' : 'pt-5'">
            <h3>{{ section.title }}</h3>
            <div class="col-sm-12 col-md-6 col-lg-4 col-xl-3 mb-3 mb-sm-0" v-for="competition in section.items" :key="competition.id">
                <div class="card mt-2 mb-2">
                    <div class="card-body">
                        <h3 class="card-title">{{ competition.name }}</h3>
                        <div class="card-text">
                            <div class="row">
                                <div class="col-4">Organizer:</div>
                                <div class="col">{{ competition.organizer?.full_name ?? '—' }}</div>
                            </div>
                            <div class="row">
                                <div class="col-4">Start time:</div>
                                <div class="col">{{ formatTime(competition.start_time) }}</div>
                            </div>
                            <div class="row">
                                <div class="col-4">End time:</div>
                                <div class="col">{{ formatTime(competition.end_time) }}</div>
                            </div>
                        </div>
                        <RouterLink class="btn btn-dark" :to="'/competition/' + competition.id">View</RouterLink>
                    </div>
                </div>
            </div>
        </div>
        <p v-if="!sections.length" class="text-muted pt-3">No competitions found.</p>
    </div>
</template>
