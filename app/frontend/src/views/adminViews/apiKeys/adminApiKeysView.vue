<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
import { formatDate, formatDateTime } from '@/utils/format'
import DataTable from '@/components/generic/table/DataTable.vue'
import { onMounted, ref } from 'vue';
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert';
import { usePagedList } from '@/composables/usePagedList';
import PaginationControls from '@/components/generic/PaginationControls.vue';
import { apiClient } from '@/services/api';
import type { ApiKeyResponse, PageParams } from '@/services/api';

// Every API key in the system (MANAGE_API_KEYS), soonest expiry first, so any key can be
// found and revoked. Keys are created on the user's page or on their own profile.
type State = ApiKeyResponse['state'];
const stateFilter = ref<State | ''>('ACTIVE');

const {
    items: keys, page, pageSize, totalElements, totalPages,
    isLoading, error, load, goToPage,
} = usePagedList<ApiKeyResponse>(
    (params: PageParams) => apiClient.apiKeys.list({ ...params, state: stateFilter.value || undefined }),
    'expiresAt,asc'
);

const onFilterChange = () => {
    page.value = 0;
    load();
};

const revoke = async (key: ApiKeyResponse) => {
    if (!(await confirm({ title: 'Revoke the key', message: `Revoke "${key.name}" of ${key.owner_username}? Scripts using it stop working at once.`, confirmLabel: 'Revoke', variant: 'danger' }))) return;
    const response = await apiClient.apiKeys.revokeForUser(key.user_id, key.id);
    if (!response.success) {
        showAlert("Couldn't revoke the key.\n" + response.error.message, 'danger', 9000);
        return;
    }
    showAlert('Key revoked.', 'success');
    load();
};


onMounted(load);
</script>

<template>
    <div class="container">
        <div class="row mb-2 mt-2 align-items-center">
            <div class="col">
                <h3>API keys</h3>
                <p class="text-muted small mb-0">Create keys for a user on their page under Users.</p>
            </div>
            <div class="col-auto">
                <select v-model="stateFilter" @change="onFilterChange" class="form-select" aria-label="Filter by state">
                    <option value="ACTIVE">Active</option>
                    <option value="EXPIRED">Expired</option>
                    <option value="REVOKED">Revoked</option>
                    <option value="">All</option>
                </select>
            </div>
        </div>

        <div v-if="error" class="alert alert-danger">{{ error }}</div>
        <div v-if="isLoading" class="text-center p-4">Loading...</div>
        <div v-else>
            <DataTable>
                <thead>
                    <tr>
                        <th>Owner</th>
                        <th>Name</th>
                        <th>Key</th>
                        <th>Competition</th>
                        <th>Expires</th>
                        <th>Last used</th>
                        <th></th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-if="keys.length === 0">
                        <td colspan="7" class="text-center text-muted">No keys.</td>
                    </tr>
                    <tr v-for="key in keys" :key="key.id" :class="{ 'text-muted': key.state !== 'ACTIVE' }">
                        <td><RouterLink :to="'/admin/users/user_edit/' + key.user_id">{{ key.owner_username }}</RouterLink></td>
                        <td>
                            {{ key.name }}
                            <div v-if="key.created_by_username && key.created_by_username !== key.owner_username" class="small text-muted">
                                created by {{ key.created_by_username }}
                            </div>
                        </td>
                        <td><code>{{ key.key_prefix }}…</code></td>
                        <td>{{ key.competition_name ?? 'any' }}</td>
                        <td>
                            {{ formatDateTime(key.expires_at) }}
                            <span v-if="key.state === 'ACTIVE' && key.expires_soon" class="badge text-bg-warning ms-1">expires soon</span>
                            <span v-if="key.state !== 'ACTIVE'" class="badge text-bg-secondary ms-1">{{ key.state.toLowerCase() }}</span>
                        </td>
                        <td>{{ formatDate(key.last_used_at) }}</td>
                        <td class="text-end">
                            <button v-if="key.state === 'ACTIVE'" class="btn btn-sm btn-outline-danger" @click="revoke(key)">Revoke</button>
                        </td>
                    </tr>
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
