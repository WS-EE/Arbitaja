<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { onMounted, ref } from 'vue';
import { RouterLink } from 'vue-router';
import { apiClient } from '@/services/api';
import { usePagedList } from '@/composables/usePagedList';
import type { RoleResponse } from '@/services/api';
import PaginationControls from '@/components/generic/PaginationControls.vue';
import DataTable from '@/components/generic/table/DataTable.vue';
import SortHeader from '@/components/generic/table/SortHeader.vue';

const deleteRoleId = ref<number | undefined>();
const deleteRoleName = ref<string | undefined>();

const { items: roles, search, page, pageSize, totalElements, totalPages, isLoading, error,
        sortField, sortDir, load, onSearchInput, goToPage, setSort } =
    usePagedList<RoleResponse>((params) => apiClient.roles.list(params), 'id,asc');

const setRoleToDelete = (id?: number, name?: string) => {
    deleteRoleId.value = id;
    deleteRoleName.value = name;
};

const deleteRole = async () => {
    try {
        if (deleteRoleId.value === undefined) throw new Error('Role ID is undefined');
        const response = await apiClient.roles.delete(deleteRoleId.value)
        if (!response.success) throw new Error(response.error.message)
        showAlert(`Role "${deleteRoleName.value}" deleted successfully.`, 'success');
        await load();
    } catch (err) {
        showAlert('Couldn\'t delete role.\n' + errorMessage(err), 'danger', 9000);
    } finally {
        deleteRoleId.value = undefined;
        deleteRoleName.value = undefined;
    }
};

onMounted(async () => {
    try {
        await load();
    } catch (err) {
        showAlert('Something went wrong.\n' + errorMessage(err), 'danger', 9000);
    }
});
</script>

<template>

    <div class="container">
        <div class="row mb-2 mt-2">
            <div class="col">
                <h3>Roles</h3>
            </div>
            <div class="col-auto">
                <RouterLink to="/admin/users/role_new" class="btn btn-success">Add Role</RouterLink>
            </div>
        </div>

        <div class="mb-3">
            <input
                v-model="search"
                @input="onSearchInput"
                type="text"
                class="form-control"
                placeholder="Search roles..."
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
                        <th scope="col">Permissions</th>
                        <th scope="col"></th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="role in roles" :key="role.id">
                        <td>{{ role.id }}</td>
                        <td>
                            {{ role.name }}
                            <span v-if="role.is_system" class="badge text-bg-secondary ms-1" title="The system relies on this role: it can't be renamed or deleted">system</span>
                            <div v-if="role.description" class="text-muted small">{{ role.description }}</div>
                        </td>
                        <td>{{ role.permissions?.length ?? 0 }}</td>
                        <td class="text-end text-nowrap">
                            <RouterLink :to="'/admin/users/role_edit/' + role.id" class="btn btn-outline-success btn-sm me-1">Edit</RouterLink>
                            <button
                                v-if="!role.is_system"
                                @click.prevent="setRoleToDelete(role.id, role.name)"
                                type="button"
                                data-bs-toggle="modal"
                                data-bs-target="#deleteRoleModal"
                                class="btn btn-danger btn-sm"
                            >Delete</button>
                        </td>
                    </tr>
                    <tr v-if="!roles.length"><td colspan="4" class="text-center text-muted">No roles.</td></tr>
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

    <div class="modal fade" id="deleteRoleModal" tabindex="-1" role="dialog" aria-hidden="true">
        <div class="modal-dialog" role="document">
            <div class="modal-content">
                <div class="modal-header">
                    <h5 class="modal-title">Are you sure?</h5>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    You are about to delete <strong>{{ deleteRoleName }}</strong> (ID: {{ deleteRoleId }}).
                </div>
                <div class="modal-footer">
                    <button @click.prevent="deleteRole()" type="button" class="btn btn-danger" data-bs-dismiss="modal">Delete</button>
                    <button type="button" class="btn btn-outline-dark" data-bs-dismiss="modal">Cancel</button>
                </div>
            </div>
        </div>
    </div>
</template>
