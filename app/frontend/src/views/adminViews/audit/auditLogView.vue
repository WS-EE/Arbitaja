<script setup lang="ts">
import { formatDateTimeSeconds } from '@/utils/format'
import { onMounted, ref } from 'vue';
import PaginationControls from '@/components/generic/PaginationControls.vue';
import DataTable from '@/components/generic/table/DataTable.vue';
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
    { value: 'USER_EMAIL_CHANGED', label: 'Email changed' },
    { value: 'COMPETITOR_LINKED_TO_USER', label: 'Competitor linked to user' },
    { value: 'API_KEY_CREATED', label: 'API key created' },
    { value: 'API_KEY_REVOKED', label: 'API key revoked' },
    { value: 'ROLE_INHERITANCE_ADDED', label: 'Role inheritance added' },
    { value: 'ROLE_INHERITANCE_REMOVED', label: 'Role inheritance removed' },
    { value: 'SOD_CONSTRAINT_CREATED', label: 'Separation of duties set created' },
    { value: 'SOD_CONSTRAINT_UPDATED', label: 'Separation of duties set changed' },
    { value: 'SOD_CONSTRAINT_DELETED', label: 'Separation of duties set deleted' },
    // Spec 0024: scores and the competition lifecycle
    { value: 'SCORE_ADDED_IN_APP', label: 'Score added in the app' },
    { value: 'SCORE_CORRECTED', label: 'Score corrected' },
    { value: 'SCORES_DELETED', label: 'Scores deleted' },
    { value: 'SCORES_RESTORED', label: 'Scores restored' },
    { value: 'COMPETITION_ARCHIVED', label: 'Competition archived' },
    { value: 'COMPETITION_UNARCHIVED', label: 'Competition unarchived' },
    { value: 'COMPETITION_DELETED', label: 'Competition deleted' },
    { value: 'COMPETITION_RESTORED', label: 'Competition restored' },
    { value: 'DELETED_DATA_PURGED', label: 'Deleted data purged' },
    // Spec 0023: scoring agents and checks
    { value: 'SCORING_AGENT_REGISTERED', label: 'Scoring agent registered' },
    { value: 'SCORING_AGENT_CHANGED', label: 'Scoring agent changed' },
    { value: 'SCORING_AGENT_KEY_RENEWED', label: 'Scoring agent key renewed' },
    { value: 'SCORING_AGENT_DELETED', label: 'Scoring agent deleted' },
    { value: 'SCORING_CHECK_CREATED', label: 'Check created' },
    { value: 'SCORING_CHECK_CHANGED', label: 'Check changed' },
    { value: 'SCORING_CHECK_DELETED', label: 'Check deleted' },
    { value: 'CHECK_SCRIPT_CREATED', label: 'Script created' },
    { value: 'CHECK_SCRIPT_CHANGED', label: 'Script changed' },
    { value: 'CHECK_SCRIPT_DELETED', label: 'Script deleted' },
    { value: 'TARGET_HOST_CREATED', label: 'Target host created' },
    { value: 'TARGET_HOST_CHANGED', label: 'Target host changed' },
    { value: 'TARGET_HOST_DELETED', label: 'Target host deleted' },
    { value: 'COMPETITOR_VARIABLES_CHANGED', label: 'Competitor variables changed' },
    { value: 'COMPETITOR_AGENT_CHANGED', label: "Competitor's agent changed" },
    { value: 'SCORE_HELD', label: 'Points set by hand (held)' },
    { value: 'SCORE_RELEASED', label: 'Released to agent' },
    { value: 'AGENT_SCORING_CLOSED', label: 'Agent scoring closed' },
    { value: 'AGENT_SCORING_REOPENED', label: 'Agent scoring reopened' },
    { value: 'SIGNUP_DECLINED', label: 'Signup declined' },
    // Spec 0042: the Server Built-in Agent
    { value: 'BUILTIN_AGENT_SETTINGS_CHANGED', label: 'Built-in agent settings changed' },
    { value: 'BUILTIN_AGENT_LOGIN_CHANGED', label: 'Built-in agent logins changed' },
    { value: 'BUILTIN_AGENT_SECRET_SET', label: 'Built-in agent key or password set' },
    { value: 'BUILTIN_AGENT_SECRET_REMOVED', label: 'Built-in agent key or password removed' },
    { value: 'BUILTIN_AGENT_HOST_KEY_ADDED', label: 'Built-in agent host key added' },
    { value: 'BUILTIN_AGENT_HOST_KEY_REMOVED', label: 'Built-in agent host key removed' },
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
        case 'SCORE_ADDED_IN_APP':
        case 'SCORE_HELD':
            return `${detail(event, 'criterion_name')}: ${detail(event, 'points')} for competitor #${detail(event, 'competitor_id')}${inCompetition}`;
        case 'SCORE_CORRECTED':
            return `${detail(event, 'criterion_name')}: ${detail(event, 'old_points')} → ${detail(event, 'new_points')}${inCompetition}`;
        case 'SCORE_RELEASED':
            return `${detail(event, 'criterion_name')} for competitor #${detail(event, 'competitor_id')}${inCompetition}`;
        case 'SCORES_DELETED':
        case 'SCORES_RESTORED':
            return `${detail(event, 'count')} score(s)${inCompetition}`;
        case 'COMPETITION_ARCHIVED':
        case 'COMPETITION_UNARCHIVED':
        case 'COMPETITION_RESTORED':
        case 'AGENT_SCORING_CLOSED':
        case 'AGENT_SCORING_REOPENED':
            return competition;
        case 'COMPETITION_DELETED':
            return `${competition} (${detail(event, 'score_count')} scores, purged on ${detail(event, 'purge_date')})`;
        case 'DELETED_DATA_PURGED':
            return detail(event, 'competition_names') || 'deleted scores, unused competitors and criteria';
        case 'SCORING_AGENT_REGISTERED':
        case 'SCORING_AGENT_CHANGED':
        case 'SCORING_AGENT_KEY_RENEWED':
        case 'SCORING_AGENT_DELETED':
            return `${detail(event, 'agent_name')}${inCompetition}`;
        case 'CHECK_SCRIPT_CREATED':
        case 'CHECK_SCRIPT_CHANGED':
        case 'CHECK_SCRIPT_DELETED':
            return `${detail(event, 'name')} (sha256 ${detail(event, 'sha256').slice(0, 12)}…)${inCompetition}`;
        case 'TARGET_HOST_CREATED':
        case 'TARGET_HOST_CHANGED':
        case 'TARGET_HOST_DELETED':
            return `${detail(event, 'name')}: ${detail(event, 'address')}${inCompetition}`;
        case 'SCORING_CHECK_CREATED':
        case 'SCORING_CHECK_CHANGED':
        case 'SCORING_CHECK_DELETED':
            return `check of ${detail(event, 'criterion_name')}${inCompetition}`;
        case 'COMPETITOR_VARIABLES_CHANGED':
            return `competitor #${detail(event, 'competitor_id')}${inCompetition}`;
        case 'COMPETITOR_AGENT_CHANGED':
            return `competitor #${detail(event, 'competitor_id')} → ${detail(event, 'agent_name') || 'default agent'}${inCompetition}`;
        case 'SIGNUP_DECLINED': {
            const email = detail(event, 'email');
            return email ? `${user} (${email})` : user;
        }
        case 'BUILTIN_AGENT_SETTINGS_CHANGED':
        case 'BUILTIN_AGENT_LOGIN_CHANGED':
            return event.competition_id ? competition : 'server settings';
        case 'BUILTIN_AGENT_SECRET_SET':
        case 'BUILTIN_AGENT_SECRET_REMOVED': {
            const fingerprint = detail(event, 'fingerprint');
            const what = `${detail(event, 'kind').replace('_', ' ')} of ${detail(event, 'login')}${detail(event, 'jump') === 'true' ? ' (jump)' : ''}`;
            return `${what}${fingerprint ? ' ' + fingerprint : ''}${event.competition_id ? inCompetition : ''}`;
        }
        case 'BUILTIN_AGENT_HOST_KEY_ADDED':
        case 'BUILTIN_AGENT_HOST_KEY_REMOVED':
            return `${detail(event, 'host_name')} ${detail(event, 'fingerprint')} (${detail(event, 'source')})${inCompetition}`;
        case 'USER_EMAIL_CHANGED':
            return `${user}: ${detail(event, 'old_email') || '—'} → ${detail(event, 'email') || '—'}`;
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
            <DataTable>
                <thead>
                    <tr>
                        <th scope="col">When</th>
                        <th scope="col">Who</th>
                        <th scope="col">Action</th>
                        <th scope="col">What</th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="event in events" :key="event.id">
                        <td class="small text-nowrap">{{ formatDateTimeSeconds(event.occurred_at) }}</td>
                        <td>{{ detail(event, 'actor_username') || (event.actor_user_id ? '#' + event.actor_user_id : 'system') }}</td>
                        <td>{{ actionLabel(event.action) }}</td>
                        <td>{{ describe(event) }}</td>
                    </tr>
                    <tr v-if="!events.length"><td colspan="4" class="text-center text-muted">No events.</td></tr>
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
