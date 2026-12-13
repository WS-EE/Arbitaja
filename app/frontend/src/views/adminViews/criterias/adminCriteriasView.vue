<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { onMounted, ref } from 'vue';
import { RouterLink } from 'vue-router';
import { apiClient, ensureOk } from '@/services/api';
import { usePagedList } from '@/composables/usePagedList';
import type { ScoringCriterionResponse } from '@/services/api';
import PaginationControls from '@/components/generic/PaginationControls.vue';
import DataTable from '@/components/generic/table/DataTable.vue';
import SortHeader from '@/components/generic/table/SortHeader.vue';

const deleteId = ref<number | undefined>();
const deleteName = ref<string | undefined>();

const { items: criterias, search, page, pageSize, totalElements, totalPages, isLoading, error,
        sortField, sortDir, load, onSearchInput, goToPage, setSort } =
    usePagedList<ScoringCriterionResponse>((params) => apiClient.scoring.criteria.list(params), 'id,asc');

const setToDelete = async (id?: number, name?: string) => {
    deleteId.value = id;
    deleteName.value = name;
    if (await confirm({ title: 'Delete the criterion', message: `Delete the criterion "${name}" (ID: ${id}) for good? It is removed from every competition it is linked to.`, confirmLabel: 'Delete', variant: 'danger' })) {
        await deleteCriteria();
    } else {
        deleteId.value = undefined; deleteName.value = undefined;
    }
};

const deleteCriteria = async () => {
    try {
        if (deleteId.value === undefined) throw new Error('No criteria selected');
        const response = await apiClient.scoring.criteria.remove(deleteId.value);
        ensureOk(response)
        showAlert('Criteria "' + deleteName.value + '" deleted.', 'success');
        await load();
    } catch (e) {
        showAlert('Could not delete criteria.\n' + errorMessage(e), 'danger', 9000);
    } finally {
        deleteId.value = undefined;
        deleteName.value = undefined;
    }
};

onMounted(() => load());
</script>

<template>
    <div class="container">
        <div class="row mb-3 mt-2">
            <div class="col">
                <h3>Scoring Criteria</h3>
            </div>
            <div class="col-auto">
                <RouterLink to="/admin/criteria/new" class="btn btn-success">Add Criteria</RouterLink>
            </div>
        </div>

        <div class="mb-3">
            <input
                v-model="search"
                @input="onSearchInput"
                type="text"
                class="form-control"
                placeholder="Search criteria..."
            />
        </div>

        <div v-if="error" class="alert alert-danger">{{ error }}</div>
        <div v-if="isLoading" class="text-center p-4">Loading...</div>
        <div v-else>
            <DataTable>
                <thead>
                    <tr>
                        <SortHeader field="id" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">ID</SortHeader>
                        <SortHeader field="name" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Name</SortHeader>
                        <SortHeader field="totalPoints" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Max points</SortHeader>
                        <th scope="col" class="d-none d-md-table-cell">Description</th>
                        <th scope="col"></th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="criteria in criterias" :key="criteria.id">
                        <td>{{ criteria.id }}</td>
                        <td>{{ criteria.name }} <span v-if="criteria.is_manual" class="badge text-bg-secondary">manual</span></td>
                        <td>{{ criteria.total_points }}</td>
                        <td class="d-none d-md-table-cell text-truncate" style="max-width: 24rem">{{ criteria.description }}</td>
                        <td class="text-end text-nowrap">
                            <RouterLink :to="'/admin/criteria/edit/' + criteria.id" class="btn btn-outline-success btn-sm me-1">Edit</RouterLink>
                            <button
                                @click.prevent="setToDelete(criteria.id, criteria.name)"
                                type="button"
                                class="btn btn-danger btn-sm"
                            >Delete</button>
                        </td>
                    </tr>
                    <tr v-if="!criterias.length"><td colspan="5" class="text-center text-muted">No criteria.</td></tr>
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
    </div>

</template>
