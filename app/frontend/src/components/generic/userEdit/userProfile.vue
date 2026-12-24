<script setup lang="ts">
import { formatDate } from '@/utils/format'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'

// import ref and onmount
import { onMounted, ref, computed, watch } from 'vue';
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import { useUserStore } from "@/stores/userStore";
import {apiClient, UserProfileResponse, SchoolResponse, UpdateUserRequest, RoleResponse, RoleAssignmentResponse, RoleAssignmentRequest, CompetitionResponse, CompetitorResponse, ensureOk } from '@/services/api'

const store = useUserStore();

const userEditRequest = ref<UpdateUserRequest>({} as UpdateUserRequest)

// Use props to get user profile
const props = defineProps({
    user: {
        type: Object as () => UserProfileResponse,
        required: true
    }
})

const emit = defineEmits(['userUpdate'])

// Edit a copy: props.user can be the shared user store's data (own profile), which must
// only change after a successful save.
const cloneUser = (source: UserProfileResponse): UserProfileResponse => JSON.parse(JSON.stringify(source))
const user = ref<UserProfileResponse>(cloneUser(props.user))
watch(() => props.user, (value) => { user.value = cloneUser(value) })

// Get school list
const allSchools = ref<SchoolResponse[]>([]);
const allRoles = ref<RoleResponse[]>([]);
// Global assignments are checkboxes; competition assignments (judge, organiser, ...) a list.
const selectedRoleIds = ref<number[]>([]);
const scopedAssignments = ref<RoleAssignmentRequest[]>([]);
const assignments = ref<RoleAssignmentResponse[]>([]);
const competitions = ref<CompetitionResponse[]>([]);
const newScopedRoleId = ref<number | null>(null);
const newScopedCompetitionId = ref<number | null>(null);
const globalRoles = computed(() => allRoles.value.filter(r => r.assignable_scope !== 'competition'));
const competitionRoles = computed(() => allRoles.value.filter(r => r.assignable_scope !== 'global'));

// Set user parameters to empty
const isAdmin = computed(() => store.hasPrivilege('MANAGE_USERS'))
const canViewSchools = computed(() => store.hasPrivilege('VIEW_SCHOOLS'))
// Changing roles is its own permission; the backend also refuses roles with permissions you
// don't hold, and new roles for yourself. Saving replaces every assignment, so the editor also
// needs VIEW_USERS to load the current ones (competition assignments included) first.
const canSeeAssignments = computed(() => store.hasPrivilege('VIEW_USERS'))
const canAssignRoles = computed(() => store.hasPrivilege('ASSIGN_ROLES') && store.hasPrivilege('VIEW_ROLES') && canSeeAssignments.value)
// API keys: your own on your profile (creating needs RECORD_SCORING_RESULTS), anyone's with
// MANAGE_API_KEYS on the admin user page.
const isOwnProfile = computed(() => props.user.id === store.id)
const showApiKeys = computed(() => isOwnProfile.value || store.hasPrivilege('MANAGE_API_KEYS'))
const canCreateApiKeys = computed(() => isOwnProfile.value ? store.hasPrivilegeInAnyScope('RECORD_SCORING_RESULTS') : true)
// login_enabled comes only from the admin user endpoints; the own profile (from the store) has none.
const canSetLoginEnabled = computed(() => isAdmin.value && user.value.login_enabled !== undefined)
const isLoading = ref(true)

const searchSchools = ref('')
// The user can switch roles while the profile is open.
watch(canViewSchools, async (allowed, wasAllowed, onCleanup) => {
    if (!allowed) {
        allSchools.value = []
        searchSchools.value = ''
        if (wasAllowed && user.value.personal_data) {
            user.value.personal_data.school = props.user.personal_data?.school
        }
        return
    }
    let stale = false
    onCleanup(() => { stale = true })
    const response = await apiClient.schools.list({ size: 500 })
    if (stale || !canViewSchools.value) return
    if (!response.success) {
        showAlert('Could not load schools.\n' + response.error.message, 'danger', 9000)
        return
    }
    allSchools.value = response.data.content
}, { immediate: true })

// Saving replaces every assignment: the editor is offered only once the roles and the user's current
// assignments have loaded, or Save Roles would send an empty list and remove them all.
// The failures are kept apart from "not loaded yet", so the note below doesn't show while they load.
const rolesLoaded = ref(false);
const assignmentsLoaded = ref(false);
const rolesFailed = ref(false);
const assignmentsFailed = ref(false);
const canEditRoles = computed(() => canAssignRoles.value && rolesLoaded.value && assignmentsLoaded.value);

const getRoles = async () => {
    rolesLoaded.value = false;
    try {
        const response = await apiClient.roles.list({ size: 500 });
        ensureOk(response)
        allRoles.value = response.data.content;
        const competitionResponse = await apiClient.competitions.list({ size: 500 });
        ensureOk(competitionResponse)
        competitions.value = competitionResponse.data.content;
        rolesLoaded.value = true;
    } catch (error) {
        rolesFailed.value = true;
        showAlert('Couldn\'t load roles.\n' + errorMessage(error), 'danger', 9000);
    }
};

const getAssignments = async () => {
    const response = await apiClient.users.roles(props.user.id);
    if (!response.success) {
        assignmentsLoaded.value = false;
        assignmentsFailed.value = true;
        showAlert((canAssignRoles.value ? 'Couldn\'t load the user\'s roles, so they can\'t be changed here.\n'
            : 'Couldn\'t load the user\'s roles.\n') + response.error.message, 'danger', 9000);
        return;
    }
    assignments.value = response.data;
    selectedRoleIds.value = response.data.filter(a => a.competition_id == null).map(a => a.role_id);
    scopedAssignments.value = response.data
        .filter(a => a.competition_id != null)
        .map(a => ({ role_id: a.role_id, competition_id: a.competition_id }));
    assignmentsLoaded.value = true;
    assignmentsFailed.value = false;
};

const globalAssignments = computed(() => assignments.value.filter(a => a.competition_id == null));
const competitionAssignments = computed(() => assignments.value.filter(a => a.competition_id != null));
const roleName = (roleId: number): string =>
    allRoles.value.find(r => r.id === roleId)?.name ?? assignments.value.find(a => a.role_id === roleId)?.role_name ?? `role ${roleId}`;
const competitionName = (competitionId?: number): string =>
    competitions.value.find(c => c.id === competitionId)?.name
    ?? assignments.value.find(a => a.competition_id === competitionId)?.competition_name
    ?? `competition ${competitionId}`;

const addScopedAssignment = () => {
    if (newScopedRoleId.value == null || newScopedCompetitionId.value == null) return;
    const exists = scopedAssignments.value.some(a =>
        a.role_id === newScopedRoleId.value && a.competition_id === newScopedCompetitionId.value);
    if (!exists) {
        scopedAssignments.value.push({ role_id: newScopedRoleId.value, competition_id: newScopedCompetitionId.value });
    }
    newScopedRoleId.value = null;
    newScopedCompetitionId.value = null;
};

const removeScopedAssignment = (index: number) => {
    scopedAssignments.value.splice(index, 1);
};

const grantedBy = (roleId: number, competitionId?: number): string => {
    const assignment = assignments.value.find(a => a.role_id === roleId && a.competition_id == competitionId);
    if (!assignment) return '';
    const date = assignment.created_at ? formatDate(assignment.created_at) : '';
    return assignment.granted_by_username
        ? `granted by ${assignment.granted_by_username}${date ? ' on ' + date : ''}`
        : (date ? `since ${date}` : '');
};

const saveRoles = async () => {
    if (!canEditRoles.value) return;
    try {
        const response = await apiClient.users.overwriteUserRoles(props.user.id, [
            ...selectedRoleIds.value.map(roleId => ({ role_id: roleId })),
            ...scopedAssignments.value,
        ]);
        ensureOk(response)
        if (canSeeAssignments.value) await getAssignments();
        showAlert('Roles updated successfully.', 'success');
    } catch (error) {
        showAlert('Couldn\'t update roles.\n' + errorMessage(error), 'danger', 9000);
    }
};

// Spec 0034: the competitors linked to this user ("Competes as").
const canSeeCompetitors = computed(() => store.hasPrivilege('VIEW_COMPETITORS'))
const linkedCompetitors = ref<CompetitorResponse[]>([])
const getLinkedCompetitors = async () => {
  const res = await apiClient.competitors.linkedTo(props.user.id)
  if (res.success) linkedCompetitors.value = res.data.content ?? []
}

onMounted(async () => {
  if (canAssignRoles.value) await getRoles();
  if (canSeeAssignments.value) await getAssignments();
  if (canSeeCompetitors.value) await getLinkedCompetitors();
  isLoading.value = false;
});

// filter schools based on name
const filteredSchools = computed(() => {
  const query = searchSchools.value.toLowerCase()
  return allSchools.value.filter(school =>
    school.name?.toLowerCase().includes(query)
  )
})

// Save and discard functions
const saveProfile = (async () =>{
    try {
      const response = await apiClient.users.update(props.user?.id, getEditRequestFromProfile());

      ensureOk(response)

      user.value = cloneUser(response.data)
      emit('userUpdate', response.data)

      // Display a success message to user
      showAlert('Success!\nChanges have been saved.', 'success')

    } catch (error) {
        showAlert('Failed to save changes!.\n' + errorMessage(error) + '\nFor more information check console log.', 'danger', 6000)
    }
});
function discardChanges(){
    try {
        user.value = cloneUser(props.user)

        // Tell user that changes were discarded
        showAlert('Changes were discarded', 'warning', 3000)
    } catch (error) {
        showAlert('Error!.\n' + errorMessage(error) + '', 'danger')
    }
}

// Change school function.
function changeSchool(id: number, name?: string){
  if(!user.value.personal_data) {
    throw new Error('User personal data is undefined')
  }
    user.value.personal_data.school = { id: id, name: name }
}

import { useRouter } from 'vue-router';
const router = useRouter();

function getEditRequestFromProfile() {
  userEditRequest.value = {
    full_name: user.value.personal_data?.full_name || '',
    email: user.value.personal_data?.email || '',
    school_id: canViewSchools.value ? user.value.personal_data?.school?.id : undefined,
    username: user.value.username,
    login_enabled: canSetLoginEnabled.value ? user.value.login_enabled : undefined,
  }
  return userEditRequest.value
}

// Import password reset
import changePassword from './changePassword.vue';
import apiKeysCard from '@/components/generic/apiKeys/apiKeysCard.vue';

</script>

<template>
    <div v-if="isLoading" class="position-absolute top-50 start-50">
        <PulseLoader />
    </div>
    <div v-else>
        <div class="container p-3 container-bottom">
            <h1 class="">User Profile</h1>
            <hr>

            <!-- Personal data start block -->
            <h5>Personal Data</h5>
            <div class="row justify-content-start pt-3">
                <div class="col">
                    <label for="fullName" class="form-label">Full Name</label>
                </div>
                <div class="col">
                    <input
                        type="text"
                        class="form-control"
                        name=""
                        id="fullName"
                        v-model="user.personal_data!.full_name"
                    />
                </div>
            </div>
            <div class="row justify-content-start pt-3">
                <div class="col">
                    <label for="email" class="form-label">Email</label>
                </div>
                <div class="col">
                    <input
                        type="email"
                        class="form-control"
                        v-model="user.personal_data!.email"
                        id="email"
                    />
                </div>
            </div>
            <!-- School logic -->
            <div class="row pt-3">
                <div class="col">
                    <label for="">School</label>
                </div>
                <div class="col">
                    <span v-if="!canViewSchools">{{ user.personal_data?.school?.name || 'No school' }}</span>
                    <div v-else class="btn-group">
                        <button type="button" class="btn btn-outline-dark dropdown-toggle" data-bs-toggle="dropdown"
                                :disabled="!allSchools.length" aria-haspopup="true" aria-expanded="false">
                            {{ user.personal_data!.school?.name || '' }}
                        </button>
                        <ul class="dropdown-menu">
                            <!-- Search bar for schools -->
                            <li class="px-2 py-1">
                                <div class="input-group rounded">
                                    <input type="search" class="form-control rounded ms-1 me-1"
                                        placeholder="Search" aria-label="Search" aria-describedby="search-addon"
                                        v-model="searchSchools"
                                    />
                                </div>
                            </li>
                            <!-- Dropdown menu links -->
                            <li 
                                v-for="school in filteredSchools" :key="school.id"
                                @click="changeSchool(school.id, school.name)" 
                                class="dropdown-item"
                            >
                                {{ school.name }}
                            </li>
                        </ul>
                    </div>
                </div>
            </div>
            <!-- Password Reset -->
            <div class="row pt-3">
                <div class="col">
                    <p>Password</p>
                </div>
                <div class="col">
                    <changePassword :isAdmin="isAdmin" :userId="user.id"/>
                </div>
            </div>

            <!-- System data start block -->
            <h5 class="pt-3">System Data</h5>
            <div class="row pt-3">
                <div class="col">
                    <label for="username" class="form-label">Logon Username</label>
                </div>
                <div class="col">
                    <input
                        type="text"
                        class="form-control"
                        v-model="user.username"
                        id="username"
                    />
                </div>
            </div>

            <div v-if="canSetLoginEnabled" class="row pt-3">
                <div class="col">
                    <label for="loginEnabled" class="form-label">Password login</label>
                </div>
                <div class="col">
                    <div class="form-check">
                        <input id="loginEnabled" v-model="user.login_enabled" class="form-check-input" type="checkbox" />
                        <label class="form-check-label" for="loginEnabled">Can log in with a password</label>
                    </div>
                    <div class="form-text">Turn off for script accounts: their API keys keep working.</div>
                </div>
            </div>

            <!-- Roles: global ones, then those limited to one competition -->
            <div class="row pt-3">
                <div class="col">
                    <label>Roles</label>
                    <div class="form-text">A competition role (judge, organiser) counts only in its competition.</div>
                </div>
                <div class="col">
                    <div v-if="canEditRoles">
                        <div class="d-flex flex-wrap gap-2 mb-2">
                            <div
                                v-for="role in globalRoles"
                                :key="role.id"
                                class="form-check"
                            >
                                <input
                                    class="form-check-input"
                                    type="checkbox"
                                    :id="'role-' + role.id"
                                    :value="role.id"
                                    v-model="selectedRoleIds"
                                />
                                <label class="form-check-label" :for="'role-' + role.id">
                                    {{ role.name }}
                                    <small v-if="grantedBy(role.id)" class="text-muted">({{ grantedBy(role.id) }})</small>
                                </label>
                            </div>
                        </div>

                        <ul v-if="scopedAssignments.length" class="list-group mb-2">
                            <li
                                v-for="(assignment, index) in scopedAssignments"
                                :key="assignment.role_id + '-' + assignment.competition_id"
                                class="list-group-item d-flex justify-content-between align-items-center"
                            >
                                <span>
                                    {{ roleName(assignment.role_id) }} in {{ competitionName(assignment.competition_id) }}
                                    <small v-if="grantedBy(assignment.role_id, assignment.competition_id)" class="text-muted">
                                        ({{ grantedBy(assignment.role_id, assignment.competition_id) }})
                                    </small>
                                </span>
                                <button
                                    type="button"
                                    class="btn btn-sm btn-outline-danger"
                                    :aria-label="'Remove ' + roleName(assignment.role_id)"
                                    @click="removeScopedAssignment(index)"
                                ><i class="bi bi-x"></i></button>
                            </li>
                        </ul>

                        <div v-if="competitionRoles.length" class="input-group input-group-sm mb-2">
                            <select v-model="newScopedRoleId" class="form-select" aria-label="Competition role">
                                <option :value="null" disabled>Competition role…</option>
                                <option v-for="role in competitionRoles" :key="role.id" :value="role.id">{{ role.name }}</option>
                            </select>
                            <select v-model="newScopedCompetitionId" class="form-select" aria-label="Competition">
                                <option :value="null" disabled>in competition…</option>
                                <option v-for="competition in competitions" :key="competition.id" :value="competition.id">{{ competition.name }}</option>
                            </select>
                            <button
                                type="button"
                                class="btn btn-outline-secondary"
                                :disabled="newScopedRoleId == null || newScopedCompetitionId == null"
                                @click="addScopedAssignment"
                            >Add</button>
                        </div>
                        <button @click.prevent="saveRoles" class="btn btn-sm btn-outline-primary">Save Roles</button>
                    </div>
                    <div v-else-if="canAssignRoles && (rolesFailed || assignmentsFailed)" class="text-danger small">
                        The roles couldn't be loaded, so they can't be changed here. Reload the page to try again.
                    </div>
                    <div v-else-if="canAssignRoles" class="text-muted small">Loading roles…</div>
                    <ul v-else-if="canSeeAssignments" class="list-group">
                        <li v-for="assignment in globalAssignments" :key="assignment.id" class="list-group-item disabled">
                            {{ assignment.role_name }}
                            <small v-if="grantedBy(assignment.role_id)" class="text-muted">({{ grantedBy(assignment.role_id) }})</small>
                        </li>
                        <li v-for="assignment in competitionAssignments" :key="assignment.id" class="list-group-item disabled">
                            {{ assignment.role_name }} in {{ assignment.competition_name }}
                        </li>
                    </ul>
                    <ul v-else class="list-group list-group-horizontal">
                        <li v-for="role in user.roles" :key="role.id" class="list-group-item disabled">{{ role.name }}</li>
                    </ul>
                </div>
            </div>

            <div v-if="canSeeCompetitors && linkedCompetitors.length" class="row mt-3">
                <div class="col-12">
                    <h5>Competes as</h5>
                    <ul class="list-group list-group-horizontal flex-wrap">
                        <li v-for="c in linkedCompetitors" :key="c.id" class="list-group-item">{{ c.alias }} (competitor {{ c.id }})</li>
                    </ul>
                </div>
            </div>

            <apiKeysCard v-if="showApiKeys" :userId="isOwnProfile ? undefined : user.id" :canCreate="canCreateApiKeys" />
        </div>
        <!-- Action Buttons -->
        <div class="container d-flex justify-content-end align-items-end pt-3 pb-4 mb-3">
            <button @click.prevent="saveProfile" class="btn btn-success me-3">Save<i class="ms-1 bi bi-floppy"></i></button>
            <button @click="discardChanges" class="btn btn-outline-danger me-3">Discard<i class="ms-1 bi bi-trash"></i></button>
            <button v-if="isAdmin" @click="router.back()" class="btn btn-outline-dark me-3">Go Back</button>
        </div>
    </div>
</template>
