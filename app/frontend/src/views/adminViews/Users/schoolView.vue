<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { onMounted, ref } from 'vue';
import { apiClient } from '@/services/api';
import { usePagedList } from '@/composables/usePagedList';
import type { SchoolResponse } from '@/services/api';
import PaginationControls from '@/components/generic/PaginationControls.vue';
import DataTable from '@/components/generic/table/DataTable.vue';
import SortHeader from '@/components/generic/table/SortHeader.vue';

const { items: schools, search, page, pageSize, totalElements, totalPages, isLoading, error,
        sortField, sortDir, load, onSearchInput, goToPage, setSort } =
    usePagedList<SchoolResponse>((params) => apiClient.schools.list(params), 'id,asc');

// Add school modal state
const newSchoolName = ref('');

const createSchool = async () => {
    try {
        if (!newSchoolName.value.trim()) return;
        const response = await apiClient.schools.create({ name: newSchoolName.value.trim() });
        if (!response.success) throw new Error(response.error.message || 'Unknown error');
        showAlert('School "' + newSchoolName.value + '" created.', 'success');
        newSchoolName.value = '';
        await load();
    } catch (e) {
        showAlert('Could not create school.\n' + errorMessage(e), 'danger', 9000);
    }
};

// Edit school modal state
const editSchoolId = ref<number | undefined>();
const editSchoolName = ref('');

const setSchoolToEdit = (id?: number, name?: string) => {
    editSchoolId.value = id;
    editSchoolName.value = name ?? '';
};

const saveSchoolEdit = async () => {
    try {
        if (editSchoolId.value === undefined) throw new Error('No school selected');
        if (!editSchoolName.value.trim()) return;
        const response = await apiClient.schools.update(editSchoolId.value, { name: editSchoolName.value.trim() });
        if (!response.success) throw new Error(response.error.message || 'Unknown error');
        showAlert('School updated.', 'success');
        editSchoolId.value = undefined;
        editSchoolName.value = '';
        await load();
    } catch (e) {
        showAlert('Could not update school.\n' + errorMessage(e), 'danger', 9000);
    }
};

// Delete school modal state
const deleteSchoolId = ref<number | undefined>();
const deleteSchoolName = ref<string | undefined>();

const setSchoolToDelete = (id?: number, name?: string) => {
    deleteSchoolId.value = id;
    deleteSchoolName.value = name;
};

const deleteSchool = async () => {
    try {
        if (deleteSchoolId.value === undefined) throw new Error('No school selected');
        const response = await apiClient.schools.remove(deleteSchoolId.value);
        if (!response.success) throw new Error(response.error.message || 'Unknown error');
        showAlert('School "' + deleteSchoolName.value + '" deleted.', 'success');
        await load();
    } catch (e) {
        showAlert('Could not delete school.\n' + errorMessage(e), 'danger', 9000);
    } finally {
        deleteSchoolId.value = undefined;
        deleteSchoolName.value = undefined;
    }
};

onMounted(() => load());
</script>

<template>
    <div class="container">
        <div class="row mb-3 mt-2">
            <div class="col">
                <h3>Schools</h3>
            </div>
            <div class="col-auto">
                <button
                    type="button"
                    class="btn btn-success"
                    data-bs-toggle="modal"
                    data-bs-target="#addSchoolModal"
                >Add School</button>
            </div>
        </div>

        <div class="mb-3">
            <input
                v-model="search"
                @input="onSearchInput"
                type="text"
                class="form-control"
                placeholder="Search schools..."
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
                        <th scope="col"></th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="school in schools" :key="school.id">
                        <td>{{ school.id }}</td>
                        <td>{{ school.name }}</td>
                        <td class="text-end text-nowrap">
                            <button
                                @click.prevent="setSchoolToEdit(school.id, school.name)"
                                type="button"
                                data-bs-toggle="modal"
                                data-bs-target="#editSchoolModal"
                                class="btn btn-outline-success btn-sm me-1"
                            >Edit</button>
                            <button
                                @click.prevent="setSchoolToDelete(school.id, school.name)"
                                type="button"
                                data-bs-toggle="modal"
                                data-bs-target="#deleteSchoolModal"
                                class="btn btn-danger btn-sm"
                            >Delete</button>
                        </td>
                    </tr>
                    <tr v-if="!schools.length"><td colspan="3" class="text-center text-muted">No schools.</td></tr>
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

    <!-- Add School Modal -->
    <div class="modal fade" id="addSchoolModal" tabindex="-1" role="dialog" aria-hidden="true">
        <div class="modal-dialog" role="document">
            <div class="modal-content">
                <div class="modal-header">
                    <h5 class="modal-title">Add School</h5>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    <label class="form-label">School Name</label>
                    <input type="text" class="form-control" v-model="newSchoolName" placeholder="Enter school name" />
                </div>
                <div class="modal-footer">
                    <button @click.prevent="createSchool()" type="button" class="btn btn-success" data-bs-dismiss="modal">Add</button>
                    <button type="button" class="btn btn-outline-dark" data-bs-dismiss="modal">Cancel</button>
                </div>
            </div>
        </div>
    </div>

    <!-- Edit School Modal -->
    <div class="modal fade" id="editSchoolModal" tabindex="-1" role="dialog" aria-hidden="true">
        <div class="modal-dialog" role="document">
            <div class="modal-content">
                <div class="modal-header">
                    <h5 class="modal-title">Edit School</h5>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    <label class="form-label">School Name</label>
                    <input type="text" class="form-control" v-model="editSchoolName" />
                </div>
                <div class="modal-footer">
                    <button @click.prevent="saveSchoolEdit()" type="button" class="btn btn-success" data-bs-dismiss="modal">Save</button>
                    <button type="button" class="btn btn-outline-dark" data-bs-dismiss="modal">Cancel</button>
                </div>
            </div>
        </div>
    </div>

    <!-- Delete School Modal -->
    <div class="modal fade" id="deleteSchoolModal" tabindex="-1" role="dialog" aria-hidden="true">
        <div class="modal-dialog" role="document">
            <div class="modal-content">
                <div class="modal-header">
                    <h5 class="modal-title">Delete School?</h5>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    You are about to permanently delete <strong>{{ deleteSchoolName }}</strong> (ID: {{ deleteSchoolId }}).
                </div>
                <div class="modal-footer">
                    <button @click.prevent="deleteSchool()" type="button" class="btn btn-danger" data-bs-dismiss="modal">Delete</button>
                    <button type="button" class="btn btn-outline-dark" data-bs-dismiss="modal">Cancel</button>
                </div>
            </div>
        </div>
    </div>
</template>
