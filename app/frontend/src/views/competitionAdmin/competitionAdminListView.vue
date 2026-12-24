<script setup lang="ts">
import { formatDateTime } from '@/utils/format'
import { computed, ref, watch } from 'vue'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import type { CompetitionResponse } from '@/services/api'
import { useUserStore } from '@/stores/userStore'
import { useClientPaging } from '@/composables/useClientPaging'
import PaginationControls from '@/components/generic/PaginationControls.vue'
import DataTable from '@/components/generic/table/DataTable.vue'
import SortHeader from '@/components/generic/table/SortHeader.vue'

/**
 * The competitions whose admin page (spec 0030) the user may open, laid out like Admin → Competitions → All competitions
 * (adminCompetitionsView.vue). The route sends panel users there. Other users can have global or scoped
 * competition access. Load the permitted rows before applying search, status, sorting and paging.
 */
const userStore = useUserStore()
const competitions = ref<CompetitionResponse[]>([])
const isLoading = ref(true)
const search = ref('')
const statusFilter = ref('')
type SortField = 'id' | 'name' | 'start_time' | 'end_time'
const sortField = ref<SortField>('id')
const sortDir = ref<'asc' | 'desc'>('asc')

// Switching roles replaces the session keys. Discard any requests still in flight for the previous roles.
watch([() => userStore.permissions, () => userStore.competitionPermissions], async ([, scoped], _, onCleanup) => {
    let cancelled = false
    onCleanup(() => { cancelled = true })
    competitions.value = []
    isLoading.value = true
    const canOpen = (id: number) => userStore.hasPrivilege('ACCESS_COMPETITION_ADMIN', id)
    const failed = (message: string) => showAlert("Couldn't load the competitions.\n" + message, 'danger', 9000)
    if (userStore.hasPrivilege('ACCESS_COMPETITION_ADMIN')) {
        const rows: CompetitionResponse[] = []
        for (let page = 0; ; page++) {
            const response = await apiClient.competitions.list({ page, size: 100, sort: 'id,asc' })
            if (cancelled) return
            if (!response.success) {
                failed(response.error.message)
                break
            }
            rows.push(...response.data.content.filter(c => canOpen(c.id)))
            if (page + 1 >= response.data.totalPages) {
                competitions.value = rows
                break
            }
        }
    } else {
        const ids = Object.keys(scoped).map(Number).filter(canOpen)
        const responses = await Promise.all(ids.map(id => apiClient.competitions.details(id)))
        if (cancelled) return
        // A deleted competition keeps its assignments until the purge, but its details return 404.
        const failure = responses.find(r => !r.success && r.error.status !== 404)
        if (failure && !failure.success) failed(failure.error.message)
        competitions.value = responses.flatMap(r => (r.success ? [r.data] : []))
    }
    isLoading.value = false
}, { immediate: true })

const statusOf = (c: CompetitionResponse) => {
    const now = Date.now()
    if (c.start_time && now < new Date(c.start_time).getTime()) return 'UPCOMING'
    if (c.end_time && now > new Date(c.end_time).getTime()) return 'FINISHED'
    return 'ONGOING'
}

const shown = computed(() => {
    const term = search.value.trim().toLowerCase()
    const rows = competitions.value.filter(c =>
        (!term || (c.name ?? '').toLowerCase().includes(term)) && (!statusFilter.value || statusOf(c) === statusFilter.value))
    const dir = sortDir.value === 'asc' ? 1 : -1
    return [...rows].sort((a, b) => {
        const x = a[sortField.value] ?? ''
        const y = b[sortField.value] ?? ''
        return (x < y ? -1 : x > y ? 1 : 0) * dir
    })
})

const paging = useClientPaging(shown)

const setSort = (field: string) => {
    if (sortField.value === field) sortDir.value = sortDir.value === 'asc' ? 'desc' : 'asc'
    else { sortField.value = field as SortField; sortDir.value = 'asc' }
}

</script>

<template>
    <div class="container">
        <div class="row mb-3 mt-2">
            <div class="col">
                <h3>Competitions</h3>
            </div>
        </div>

        <div class="row g-2 mb-3">
            <div class="col-md-6">
                <input v-model="search" type="text" class="form-control" placeholder="Search competitions..." />
            </div>
            <div class="col-md-3">
                <select v-model="statusFilter" class="form-select">
                    <option value="">All statuses</option>
                    <option value="UPCOMING">Upcoming</option>
                    <option value="ONGOING">Ongoing</option>
                    <option value="FINISHED">Finished</option>
                </select>
            </div>
        </div>

        <div v-if="isLoading" class="text-center p-4">Loading...</div>
        <div v-else>
            <DataTable>
                <thead>
                    <tr>
                        <SortHeader field="id" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">ID</SortHeader>
                        <SortHeader field="name" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Name</SortHeader>
                        <SortHeader field="start_time" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort" class="d-none d-md-table-cell">Start time</SortHeader>
                        <SortHeader field="end_time" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort" class="d-none d-md-table-cell">End time</SortHeader>
                        <th scope="col"></th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="competition in paging.pageItems.value" :key="competition.id">
                        <td>{{ competition.id }}</td>
                        <td>
                            {{ competition.name }}
                            <span v-if="competition.archived_at" class="badge text-bg-secondary ms-1">Archived</span>
                        </td>
                        <td class="d-none d-md-table-cell small">{{ formatDateTime(competition.start_time) }}</td>
                        <td class="d-none d-md-table-cell small">{{ formatDateTime(competition.end_time) }}</td>
                        <td class="text-end text-nowrap">
                            <RouterLink :to="'/competition/' + competition.id" class="btn btn-outline-dark btn-sm me-1">View</RouterLink>
                            <RouterLink :to="'/competition-admin/' + competition.id" class="btn btn-outline-success btn-sm">Edit</RouterLink>
                        </td>
                    </tr>
                    <tr v-if="!shown.length"><td colspan="5" class="text-center text-muted">No competitions.</td></tr>
                </tbody>
            </DataTable>
            <PaginationControls :page="paging.page.value" :total-pages="paging.totalPages.value"
                                :total-elements="paging.totalElements.value" :page-size="paging.pageSize.value"
                                @go-to-page="paging.goToPage" @update:page-size="paging.pageSize.value = $event" />
        </div>
    </div>
</template>
