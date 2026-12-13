<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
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

const setRoleToDelete = async (id?: number, name?: string) => {
    deleteRoleId.value = id;
    deleteRoleName.value = name;
    if (await confirm({ title: 'Delete the role', message: `Delete the role "${name}" (ID: ${id})?`, confirmLabel: 'Delete', variant: 'danger' })) {
        await deleteRole();
    } else {
        deleteRoleId.value = undefined; deleteRoleName.value = undefined;
    }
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

</template>
