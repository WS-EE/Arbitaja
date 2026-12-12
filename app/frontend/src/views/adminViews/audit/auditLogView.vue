<script setup lang="ts">
import { onMounted, ref } from 'vue';
import PaginationControls from '@/components/generic/PaginationControls.vue';
import { usePagedList } from '@/composables/usePagedList';
import { apiClient, AuditEventResponse, PageParams } from '@/services/api';

// Spec 0005: the audit trail of role, permission and user changes. Needs VIEW_AUDIT_LOG.
type Action = AuditEventResponse['action'];

const actions: { value: Action; label: string }[] = [
    { value: 'ROLE_ASSIGNED', label: 'Role assigned' },
    { value: 'ROLE_DEASSIGNED', label: 'Role removed' },
    { value: 'PERMISSION_GRANTED', label: 'Permission granted' },
    { value: 'PERMISSION_REVOKED', label: 'Permission revoked' },
    { value: 'ROLE_CREATED', label: 'Role created' },
    { value: 'ROLE_UPDATED', label: 'Role updated' },
    { value: 'ROLE_DELETED', label: 'Role deleted' },
    { value: 'USER_CREATED', label: 'User created' },
    { value: 'USER_DELETED', label: 'User deleted' },
    { value: 'USER_LOGIN_ENABLED', label: 'Password login enabled' },
    { value: 'USER_LOGIN_DISABLED', label: 'Password login disabled' },
    { value: 'USER_PASSWORD_CHANGED', label: 'Own password changed' },
    { value: 'USER_PASSWORD_RESET', label: 'Password reset by someone else' },
    { value: 'USER_RENAMED', label: 'User renamed' },
    { value: 'COMPETITOR_LINKED_TO_USER', label: 'Competitor linked to user' },
    { value: 'API_KEY_CREATED', label: 'API key created' },
    { value: 'API_KEY_REVOKED', label: 'API key revoked' },
    { value: 'ROLE_INHERITANCE_ADDED', label: 'Role inheritance added' },
    { value: 'ROLE_INHERITANCE_REMOVED', label: 'Role inheritance removed' },
    { value: 'SOD_CONSTRAINT_CREATED', label: 'Separation of duties set created' },
    { value: 'SOD_CONSTRAINT_UPDATED', label: 'Separation of duties set changed' },
    { value: 'SOD_CONSTRAINT_DELETED', label: 'Separation of duties set deleted' },
];
const actionLabel = (action: Action) => actions.find(a => a.value === action)?.label ?? action;

const actionFilter = ref<Action | ''>('');

const {
    items: events, page, pageSize, totalElements, totalPages,
    isLoading, error, load, goToPage,
} = usePagedList<AuditEventResponse>(
    (params: PageParams) => apiClient.audit.list({ ...params, action: actionFilter.value || undefined }),
    'id,desc'
);

const onFilterChange = () => {
    page.value = 0;
    load();
};

const detail = (event: AuditEventResponse, key: string): string => {
    const value = event.details?.[key];
    return value === undefined || value === null ? '' : String(value);
};

// One readable line per event, built from the names stored at the time of the change.
const describe = (event: AuditEventResponse): string => {
    const user = detail(event, 'username') || (event.target_user_id ? `user #${event.target_user_id}` : '');
    const role = detail(event, 'role_name') || (event.role_id ? `role #${event.role_id}` : '');
    const permission = detail(event, 'permission_key');
    const competition = detail(event, 'competition_name') || (event.competition_id ? `competition #${event.competition_id}` : '');
    const inCompetition = competition ? ` in ${competition}` : '';
    switch (event.action) {
        case 'ROLE_ASSIGNED': return `${role} → ${user}${inCompetition}`;
        case 'ROLE_DEASSIGNED': return `${role} ✕ ${user}${inCompetition}`;
        case 'PERMISSION_GRANTED': return `${permission} → ${role}`;
        case 'PERMISSION_REVOKED': return `${permission} ✕ ${role}`;
        case 'ROLE_UPDATED': {
            const oldName = detail(event, 'old_role_name');
            return oldName ? `${oldName} → ${role}` : role;
        }
        case 'ROLE_CREATED':
        case 'ROLE_DELETED': return role;
        case 'ROLE_INHERITANCE_ADDED': return `${role} inherits ${detail(event, 'junior_role_name')}`;
        case 'ROLE_INHERITANCE_REMOVED': return `${role} ✕ ${detail(event, 'junior_role_name')}`;
        case 'SOD_CONSTRAINT_CREATED':
        case 'SOD_CONSTRAINT_UPDATED':
        case 'SOD_CONSTRAINT_DELETED':
            return `${detail(event, 'sod_constraint_name')} (${detail(event, 'kind')}, ${detail(event, 'cardinality')} of ${detail(event, 'role_names')})`;
        case 'API_KEY_CREATED':
        case 'API_KEY_REVOKED': {
            const keyName = detail(event, 'key_name');
            return keyName ? `"${keyName}" of ${user}` : user;
        }
        default: return user;
    }
};

onMounted(load);
</script>

<template>
    <div class="container">
        <div class="row mb-2 mt-2 align-items-center">
            <div class="col">
                <h3>Audit log</h3>
            </div>
            <div class="col-auto">
                <select v-model="actionFilter" @change="onFilterChange" class="form-select" aria-label="Filter by action">
                    <option value="">All actions</option>
                    <option v-for="a in actions" :key="a.value" :value="a.value">{{ a.label }}</option>
                </select>
            </div>
        </div>

        <div v-if="error" class="alert alert-danger">{{ error }}</div>
        <div v-if="isLoading" class="text-center p-4">Loading...</div>
        <div v-else>
            <div class="row border-5 border rounded m-2 p-2 align-items-center fw-bold user-select-none">
                <div class="col-3">When</div>
                <div class="col-2">Who</div>
                <div class="col-2">Action</div>
                <div class="col-5">What</div>
            </div>
            <div v-if="events.length === 0" class="text-center text-muted p-3">No events.</div>
            <div
                v-for="event in events"
                :key="event.id"
                class="row border-2 border rounded m-2 p-2 align-items-center"
            >
                <div class="col-3">{{ new Date(event.occurred_at).toLocaleString() }}</div>
                <div class="col-2">{{ detail(event, 'actor_username') || (event.actor_user_id ? '#' + event.actor_user_id : 'system') }}</div>
                <div class="col-2">{{ actionLabel(event.action) }}</div>
                <div class="col-5">{{ describe(event) }}</div>
            </div>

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
