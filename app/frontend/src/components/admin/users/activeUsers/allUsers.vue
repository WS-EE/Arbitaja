<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { confirm } from '@/composables/useConfirm'
import { onMounted, ref } from 'vue';
import { RouterLink } from 'vue-router';
import { ensureAuthRehydrated } from '@/composables/useAuthRehydrate';
import { useUserStore } from '@/stores/userStore';
import { apiClient } from '@/services/api';
import { usePagedList } from '@/composables/usePagedList';
import type { UserProfileResponse } from '@/services/api';
import PaginationControls from '@/components/generic/PaginationControls.vue';
import DataTable from '@/components/generic/table/DataTable.vue';
import SortHeader from '@/components/generic/table/SortHeader.vue';

const curUserId = ref<number | undefined>(undefined);

const { items: users, search, page, pageSize, totalElements, totalPages, isLoading, error,
        sortField, sortDir, load, onSearchInput, goToPage, setSort } =
    usePagedList<UserProfileResponse>((params) => apiClient.users.list(params), 'id,asc');

const currentUser = (id?: number) => id === curUserId.value;

const deleteUser = async (userID?: number, userName?: string) => {
    if (!(await confirm({ title: 'Delete the user', message: `Delete ${userName} (ID: ${userID})?`,
        confirmLabel: 'Delete', variant: 'danger' }))) return;
    try {
        if (userID === undefined) throw new Error('User ID is undefined');
        const response = await apiClient.users.delete(userID)
        if (!response.success) throw new Error(response.error.message)
        showAlert('User ' + userName + ' has been successfully deleted.', 'success');
        await load();
    } catch (err) {
        showAlert('Couldn\'t delete user.\n' + errorMessage(err), 'danger', 9000);
    }
};

onMounted(async () => {
    try {
        await load();
        await ensureAuthRehydrated({ force: true });
        const userStore = useUserStore();
        curUserId.value = userStore.id === null ? undefined : userStore.id;
    } catch (err) {
        showAlert('Something went wrong.\n' + errorMessage(err), 'danger', 9000);
    }
});
</script>

<template>

    <div class="container">
        <div class="row mb-2 mt-2">
            <div class="col">
                <h3>Users</h3>
            </div>
            <div class="col-auto">
                <RouterLink to="/admin/users/user_new" class="btn btn-success">Create User</RouterLink>
            </div>
        </div>

        <div class="mb-3">
            <input
                v-model="search"
                @input="onSearchInput"
                type="text"
                class="form-control"
                placeholder="Search by username or name..."
            />
        </div>

        <div v-if="error" class="alert alert-danger">{{ error }}</div>
        <div v-if="isLoading" class="text-center p-4">Loading...</div>
        <div v-else>
            <DataTable>
                <thead>
                    <tr>
                        <SortHeader field="id" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">ID</SortHeader>
                        <SortHeader field="username" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Username</SortHeader>
                        <SortHeader field="personalData.fullName" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Full name</SortHeader>
                        <th scope="col">Roles</th>
                        <th scope="col"></th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="user in users" :key="user.id">
                        <td>{{ user.id }}</td>
                        <td class="fw-semibold">{{ user.username }}</td>
                        <td>{{ user.personal_data?.full_name }}</td>
                        <td>
                            <span v-for="role in user.roles" :key="role.id" class="badge bg-secondary me-1">{{ role.name }}</span>
                        </td>
                        <td class="text-end text-nowrap">
                            <RouterLink :to="'/admin/users/user_edit/' + user.id" class="btn btn-outline-success btn-sm me-1">Edit</RouterLink>
                            <button
                                @click.prevent="deleteUser(user.id, user.username)"
                                type="button"
                                class="btn btn-danger btn-sm"
                                :class="{ disabled: currentUser(user.id) }"
                            >Delete</button>
                        </td>
                    </tr>
                    <tr v-if="!users.length"><td colspan="5" class="text-center text-muted">No users.</td></tr>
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
