<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { onMounted, ref, computed } from 'vue';
import { RouterLink } from 'vue-router';
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import { useIntervalFn } from '@vueuse/core';
import { DateTime } from 'luxon';
import { apiClient, CompetitionResponse } from '@/services/api'
import { usePagedList } from '@/composables/usePagedList'
import PaginationControls from '@/components/generic/PaginationControls.vue'

/**
 * The home page's competitions in three sections, each paged by the backend with its status filter
 * (spec 0014), so no competition is left out however many there are. One search box searches all three.
 */
const isLoading = ref(true)
const searchQuery = ref('');

const section = (title: string, status: string) => {
    const list = usePagedList<CompetitionResponse>((params) => apiClient.competitions.list({ ...params, status }), 'name,asc')
    return { title, ...list }
}
const sectionList = [
    section('Ongoing Competitions', 'ONGOING'),
    section('Upcoming Competitions', 'UPCOMING'),
    section('Finished Competitions', 'FINISHED'),
]
const sections = computed(() => sectionList.filter(s => s.totalElements.value > 0))

const onSearchInput = () => {
    for (const s of sectionList) {
        s.search.value = searchQuery.value
        s.onSearchInput()
    }
}
const loadAll = () => Promise.all(sectionList.map(s => s.load()))

// Reloaded every minute, so competitions move from upcoming to ongoing to finished without a page reload.
useIntervalFn(loadAll, 60_000)

const formatTime = (iso?: string) => (iso ? DateTime.fromISO(iso).toFormat("dd MMM yyyy - HH:mm") : '—')

onMounted(async () => {
    await loadAll();
    const failed = sectionList.find(s => s.error.value)
    if (failed) showAlert('Couldn\'t get data for competitions.\nError: ' + failed.error.value, 'danger', 9000)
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
                @input="onSearchInput"
                type="text"
                class="form-control"
                placeholder="Search competitions..."
            />
        </div>
        <div v-for="(section, index) in sections" :key="section.title" class="row" :class="index === 0 ? 'pt-3' : 'pt-5'">
            <h3>{{ section.title }}</h3>
            <div class="col-sm-12 col-md-6 col-lg-4 col-xl-3 mb-3 mb-sm-0" v-for="competition in section.items.value" :key="competition.id">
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
            <PaginationControls :page="section.page.value" :total-pages="section.totalPages.value"
                                :total-elements="section.totalElements.value" :page-size="section.pageSize.value"
                                @go-to-page="section.goToPage" @update:page-size="section.pageSize.value = $event" />
        </div>
        <p v-if="!sections.length" class="text-muted pt-3">No competitions found.</p>
    </div>
</template>
