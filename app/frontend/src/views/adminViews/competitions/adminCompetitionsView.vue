<script setup lang="ts">
import { confirmCompetitionDeletion } from '@/composables/confirmCompetitionDeletion'
import { confirm } from '@/composables/useConfirm'
import { formatDateTime } from '@/utils/format'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { computed, onMounted, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import { apiClient, ensureOk } from '@/services/api';
import { usePagedList } from '@/composables/usePagedList';
import type { CompetitionResponse, DeletedCompetitionResponse } from '@/services/api';
import PaginationControls from '@/components/generic/PaginationControls.vue';
import DataTable from '@/components/generic/table/DataTable.vue';
import SortHeader from '@/components/generic/table/SortHeader.vue';
import { useUserStore } from '@/stores/userStore';

const userStore = useUserStore();
// The Deleted tab (spec 0024) lists soft-deleted competitions until the purge; needs RESTORE_COMPETITIONS.
const canRestore = computed(() => userStore.hasPrivilege('RESTORE_COMPETITIONS'));
const view = ref<'list' | 'deleted'>('list');
const deleted = usePagedList<DeletedCompetitionResponse>((params) => apiClient.competitions.deleted(params), '');
watch(canRestore, allowed => {
    if (!allowed) {
        view.value = 'list';
        deleted.clear();
    }
});
const showDeleted = () => {
    view.value = 'deleted';
    deleted.load();
};
const restore = async (competition: DeletedCompetitionResponse) => {
    const confirmed = await confirm({ title: 'Restore the competition', message: `Restore '${competition.name}'? It comes back archived, with everything it had.`, confirmLabel: 'Restore', variant: 'primary' });
    if (!confirmed || !canRestore.value) return;
    const response = await apiClient.competitions.restore(competition.id);
    if (!canRestore.value) return;
    if (!response.success) {
        showAlert("Couldn't restore the competition.\n" + response.error.message, 'danger', 9000);
        return;
    }
    showAlert(`Competition '${competition.name}' restored as archived.`, 'success');
    await deleted.load();
};

const statusFilter = ref('');
const { items: competitions, search, page, pageSize, totalElements, totalPages, isLoading, error,
        sortField, sortDir, load, onSearchInput, goToPage, setSort } =
    usePagedList<CompetitionResponse>(
        (params) => apiClient.competitions.list({ ...params, status: statusFilter.value || undefined }),
        'id,asc'
    );

const onStatusChange = () => {
    page.value = 0;
    load();
};

const deleteCompetition = async (competition: CompetitionResponse) => {
    const typed = await confirmCompetitionDeletion(competition);
    if (typed === null) return;
    try {
        const response = await apiClient.competitions.remove(competition.id, typed);
        ensureOk(response);
        showAlert(response.data.message ?? 'Competition deleted.', 'success', 9000);
        await load();
    } catch (e) {
        showAlert('Could not delete competition.\n' + errorMessage(e), 'danger', 9000);
    }
};

onMounted(() => load());
</script>

<template>
    <div class="container">
        <div class="row mb-3 mt-2">
            <div class="col">
                <h3>Competitions</h3>
            </div>
            <div class="col-auto">
                <RouterLink to="/admin/competition/new" class="btn btn-success">Add Competition</RouterLink>
            </div>
        </div>

        <ul v-if="canRestore" class="nav nav-tabs mb-3">
            <li class="nav-item">
                <button type="button" class="nav-link" :class="{ active: view === 'list' }" @click="view = 'list'">Competitions</button>
            </li>
            <li class="nav-item">
                <button type="button" class="nav-link" :class="{ active: view === 'deleted' }" @click="showDeleted">Deleted</button>
            </li>
        </ul>

        <div v-if="canRestore && view === 'deleted'">
            <p class="text-muted small">
                Deleted competitions are hidden everywhere and purged, with their scores and check setup, on the purge date.
                Until then Restore brings one back as archived.
            </p>
            <div v-if="deleted.error.value" class="alert alert-danger">{{ deleted.error.value }}</div>
            <div v-if="deleted.isLoading.value" class="text-center p-4">Loading...</div>
            <DataTable v-else>
                <thead>
                    <tr><th scope="col">ID</th><th scope="col">Name</th><th scope="col">Deleted</th><th scope="col">By</th><th scope="col">Scores</th><th scope="col">Purge date</th><th scope="col"></th></tr>
                </thead>
                <tbody>
                    <tr v-for="competition in deleted.items.value" :key="competition.id">
                        <td>{{ competition.id }}</td>
                        <td>{{ competition.name }}</td>
                        <td class="small">{{ formatDateTime(competition.deleted_at) }}</td>
                        <td>{{ competition.deleted_by ?? '—' }}</td>
                        <td>{{ competition.score_count ?? 0 }}</td>
                        <td class="small">{{ formatDateTime(competition.purge_date) }}</td>
                        <td class="text-end">
                            <button type="button" class="btn btn-sm btn-outline-primary" @click="restore(competition)">Restore</button>
                        </td>
                    </tr>
                    <tr v-if="!deleted.items.value.length"><td colspan="7" class="text-center text-muted">No deleted competitions.</td></tr>
                </tbody>
            </DataTable>
            <PaginationControls
                :page="deleted.page.value"
                :total-pages="deleted.totalPages.value"
                :total-elements="deleted.totalElements.value"
                :page-size="deleted.pageSize.value"
                @go-to-page="deleted.goToPage"
                @update:page-size="deleted.pageSize.value = $event"
            />
        </div>

        <template v-else>
        <div class="row g-2 mb-3">
            <div class="col-md-6">
                <input
                    v-model="search"
                    @input="onSearchInput"
                    type="text"
                    class="form-control"
                    placeholder="Search competitions..."
                />
            </div>
            <div class="col-md-3">
                <select v-model="statusFilter" @change="onStatusChange" class="form-select">
                    <option value="">All statuses</option>
                    <option value="UPCOMING">Upcoming</option>
                    <option value="ONGOING">Ongoing</option>
                    <option value="FINISHED">Finished</option>
                </select>
            </div>
        </div>

        <div v-if="error" class="alert alert-danger">{{ error }}</div>
        <div v-if="isLoading" class="text-center p-4">Loading...</div>
        <div v-else>
            <DataTable>
                <thead>
                    <tr>
                        <SortHeader field="id" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">ID</SortHeader>
                        <SortHeader field="name" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Name</SortHeader>
                        <SortHeader field="startTime" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort" class="d-none d-md-table-cell">Start time</SortHeader>
                        <SortHeader field="endTime" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort" class="d-none d-md-table-cell">End time</SortHeader>
                        <th scope="col"></th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="competition in competitions" :key="competition.id">
                        <td>{{ competition.id }}</td>
                        <td>
                            {{ competition.name }}
                            <span v-if="competition.archived_at" class="badge text-bg-secondary ms-1">Archived</span>
                        </td>
                        <td class="d-none d-md-table-cell small">{{ formatDateTime(competition.start_time) }}</td>
                        <td class="d-none d-md-table-cell small">{{ formatDateTime(competition.end_time) }}</td>
                        <td class="text-end text-nowrap">
                            <RouterLink :to="'/competition/' + competition.id" class="btn btn-outline-dark btn-sm me-1">View</RouterLink>
                            <RouterLink v-if="userStore.hasPrivilege('ACCESS_COMPETITION_ADMIN', competition.id)"
                                        :to="'/competition-admin/' + competition.id" class="btn btn-outline-success btn-sm me-1">Edit</RouterLink>
                            <button
                                v-if="userStore.hasPrivilege('MANAGE_COMPETITIONS')"
                                @click.prevent="deleteCompetition(competition)"
                                type="button"
                                class="btn btn-danger btn-sm"
                            >Delete</button>
                        </td>
                    </tr>
                    <tr v-if="!competitions.length"><td colspan="5" class="text-center text-muted">No competitions.</td></tr>
                </tbody>
            </DataTable>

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
    </div>

</template>
