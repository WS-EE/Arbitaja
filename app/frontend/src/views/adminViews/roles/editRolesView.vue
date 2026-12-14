<script setup lang="ts">
import { formatDate } from '@/utils/format'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { computed, onMounted, ref } from "vue";
import { apiClient, ensureOk } from "@/services/api";
import type { PermissionResponse, RoleAssignmentResponse, RoleResponse, RoleRefResponse } from "@/services/api";
import { useUserStore } from "@/stores/userStore";
import { errorMessage } from '@/utils/errors'
import { useRoute, useRouter } from "vue-router";
import { allowedInScope, groupByObjectType, objectTypeLabel, roleScopeOptions } from "@/utils/permissions";
import type { RoleScope } from "@/utils/permissions";

const store = useUserStore();
const route = useRoute();
const router = useRouter();
const roleId = Number(route.params.id);

const roleName = ref('');
const roleDescription = ref('');
// System roles can't be renamed or deleted; their permissions can still change.
const isSystem = ref(false);
const allPermissions = ref<PermissionResponse[]>([]);
const permissionGroups = computed(() => groupByObjectType(allPermissions.value));
const selectedPermissionIds = ref<number[]>([]);
const assignableScope = ref<RoleScope>('global');
// Selected permissions that a competition-only role can't hold; the backend refuses them.
const notAllowedSelected = computed(() => allPermissions.value
    .filter(p => selectedPermissionIds.value.includes(p.id) && !allowedInScope(p, assignableScope.value))
    .map(p => p.key));

// Role hierarchy: the roles this one inherits (juniors) and those that inherit it (seniors).
const otherRoles = ref<RoleResponse[]>([]);
const selectedJuniorIds = ref<number[]>([]);
const seniors = ref<RoleRefResponse[]>([]);
// Keys the role has only through its juniors, shown as "inherited" on the permission tiles.
const inheritedKeys = ref<string[]>([]);
const isInheritedOnly = (permission: PermissionResponse) =>
  inheritedKeys.value.includes(permission.key) && !isSelected(permission.id);

// Each save replaces what it covers (the details, every permission, every inherited role), so it is offered
// only once that part has loaded: saving an empty form would remove everything.
const roleLoaded = ref(false);
const hierarchyLoaded = ref(false);

const loadHierarchy = async () => {
  const hierarchy = await apiClient.roles.hierarchy(roleId);
  if (!hierarchy.success) {
    hierarchyLoaded.value = false;
    showAlert(`Couldn't load the inherited roles, so they can't be changed now.\n${hierarchy.error.message}`, 'danger', 9000);
  } else {
    selectedJuniorIds.value = hierarchy.data.juniors.map(r => r.id);
    seniors.value = hierarchy.data.seniors;
    hierarchyLoaded.value = true;
  }
  const effective = await apiClient.roles.permissions(roleId, true);
  if (effective.success) inheritedKeys.value = effective.data.map(p => p.key);
};

const saveJuniors = async () => {
  if (!hierarchyLoaded.value) return;
  const response = await apiClient.roles.setJuniors(roleId, selectedJuniorIds.value);
  if (!response.success) {
    showAlert(`Couldn't change the inherited roles.\n${response.error.message}`, 'danger', 9000);
    await loadHierarchy();
    return;
  }
  await loadHierarchy();
  showAlert('Inherited roles updated.', 'success', 3000);
};

// AssignedUsers: who has the role (needs VIEW_USERS as well as VIEW_ROLES).
const canSeeUsers = computed(() => store.hasPrivilege('VIEW_USERS'));
const assignedUsers = ref<RoleAssignmentResponse[]>([]);

const isSelected = (id?: number) => id !== undefined && selectedPermissionIds.value.includes(id);

const togglePermission = (id?: number) => {
  if (id === undefined) return;
  const permission = allPermissions.value.find(p => p.id === id);
  if (permission && !allowedInScope(permission, assignableScope.value) && !isSelected(id)) return;
  const idx = selectedPermissionIds.value.indexOf(id);
  if (idx >= 0) {
    selectedPermissionIds.value.splice(idx, 1);
  } else {
    selectedPermissionIds.value.push(id);
  }
};

onMounted(async () => {
  try {
    const allPermissionsResponse = await apiClient.permissions.list();
    ensureOk(allPermissionsResponse)
    allPermissions.value = allPermissionsResponse.data;

    const roleResponse = await apiClient.roles.byId(roleId);
    ensureOk(roleResponse)
    roleName.value = roleResponse.data.name ?? '';
    roleDescription.value = roleResponse.data.description ?? '';
    isSystem.value = roleResponse.data.is_system;
    assignableScope.value = roleResponse.data.assignable_scope;

    selectedPermissionIds.value = roleResponse.data.permissions
      .map(permKey => allPermissions.value.find(ap => ap.key === permKey)?.id)
      .filter((id): id is number => id !== undefined);
    roleLoaded.value = true;

    const rolesResponse = await apiClient.roles.list({ size: 500 });
    if (rolesResponse.success) otherRoles.value = rolesResponse.data.content.filter(r => r.id !== roleId);
    await loadHierarchy();

    if (canSeeUsers.value) {
      const usersResponse = await apiClient.roles.users(roleId);
      if (usersResponse.success) assignedUsers.value = usersResponse.data;
    }
  } catch (error) {
    showAlert("Couldn't get data.\n" + errorMessage(error), 'danger', 9000);
  }
});

const saveRoleDetails = async () => {
  if (!roleLoaded.value) return;
  const response = await apiClient.roles.update(roleId, {
    name: roleName.value,
    description: roleDescription.value || undefined,
    assignable_scope: assignableScope.value,
  });
  if (!response.success) {
    showAlert(`Couldn't update the role.\n${response.error.message}`, 'danger', 9000);
    return;
  }
  showAlert('Role updated.', 'success', 3000);
};

const savePermissions = async () => {
  if (!roleLoaded.value) return;
  try {
    const response = await apiClient.roles.overwriteRolePermissions(roleId, { permissionIds: selectedPermissionIds.value });
    ensureOk(response)
    showAlert('Permissions updated successfully.', 'success', 3000);
  } catch (error) {
    showAlert("Couldn't update permissions.\n" + errorMessage(error), 'danger', 9000);
  }
};
</script>

<template>
  <div class="container mt-3">
    <h3>Edit Role</h3>

    <div class="mb-4 mt-3">
      <label class="form-label fw-semibold" for="roleName">
        Role Name
        <span v-if="isSystem" class="badge text-bg-secondary ms-1" title="The system relies on this role: it can't be renamed or deleted">system</span>
      </label>
      <input id="roleName" v-model="roleName" type="text" class="form-control" placeholder="Role name" :disabled="isSystem" />
      <label class="form-label fw-semibold mt-2" for="roleDescription">Description</label>
      <textarea id="roleDescription" v-model="roleDescription" class="form-control" rows="2" maxlength="500"
                placeholder="What the role is for"></textarea>
      <label class="form-label fw-semibold mt-2" for="assignableScope">Assigned</label>
      <select id="assignableScope" v-model="assignableScope" class="form-select">
        <option v-for="option in roleScopeOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
      </select>
      <div v-if="notAllowedSelected.length" class="form-text text-danger">
        A competition role can't hold {{ notAllowedSelected.join(', ') }}: remove them and save the permissions first.
      </div>
      <button class="btn btn-primary mt-2" :disabled="!roleLoaded" @click.prevent="saveRoleDetails">Save Name, Description and Scope</button>
    </div>

    <div class="mb-4">
      <div class="d-flex justify-content-between align-items-center mb-2">
        <label class="form-label fw-semibold mb-0">Permissions</label>
        <span class="text-muted small">{{ selectedPermissionIds.length }} / {{ allPermissions.length }} selected</span>
      </div>

      <div v-for="group in permissionGroups" :key="group.objectType" class="mb-3">
      <h6 class="text-muted mb-1">{{ objectTypeLabel(group.objectType) }}</h6>
      <div class="row row-cols-1 row-cols-md-2 row-cols-xl-3 g-2">
        <div v-for="permission in group.permissions" :key="permission.id" class="col">
          <div
            class="d-flex align-items-center gap-2 p-2 border rounded"
            :class="[isSelected(permission.id) ? 'border-success bg-success-subtle' : 'border-secondary-subtle',
                    { 'opacity-50': !allowedInScope(permission, assignableScope), 'border-info': isInheritedOnly(permission) }]"
                  :title="allowedInScope(permission, assignableScope) ? '' : 'Global only: a competition role can\'t hold it'"
            style="cursor: pointer"
            @click="togglePermission(permission.id)"
          >
            <input
              type="checkbox"
              class="form-check-input flex-shrink-0 mt-0"
              :checked="isSelected(permission.id)"
              @click.prevent
            />
            <div class="lh-sm" style="word-break: break-word">
              <span class="d-block fw-medium small">{{ permission.name }}</span>
              <span class="d-block text-muted" style="font-size: 0.7rem">{{ permission.key }}<span v-if="!permission.scopable" class="badge text-bg-light border ms-1">global only</span><span v-if="isInheritedOnly(permission)" class="badge text-bg-info ms-1" title="Given through an inherited role">inherited</span></span>
            </div>
          </div>
        </div>
      </div>
      </div>

      <div class="mt-3">
        <button class="btn btn-success" :disabled="!roleLoaded" @click.prevent="savePermissions">Save Permissions</button>
      </div>
    </div>

    <div class="mb-4">
      <label class="form-label fw-semibold mb-1">Inherits</label>
      <div class="form-text mt-0 mb-2">
        Users with this role also get every permission of the roles ticked here (and of the roles those inherit),
        in the same scope: inheriting a role in one competition gives its permissions in that competition only.
      </div>
      <div class="d-flex flex-wrap gap-3 mb-2">
        <div v-for="role in otherRoles" :key="role.id" class="form-check">
          <input class="form-check-input" type="checkbox" :id="'junior-' + role.id" :value="role.id" v-model="selectedJuniorIds" />
          <label class="form-check-label" :for="'junior-' + role.id">{{ role.name }}</label>
        </div>
      </div>
      <button class="btn btn-success" :disabled="!hierarchyLoaded" @click.prevent="saveJuniors">Save Inherited Roles</button>
      <div v-if="seniors.length" class="text-muted small mt-2">
        Inherited by: {{ seniors.map(r => r.name).join(', ') }}
      </div>
    </div>

    <div v-if="canSeeUsers" class="mb-4">
      <label class="form-label fw-semibold">Users with this role ({{ assignedUsers.length }})</label>
      <div v-if="assignedUsers.length === 0" class="text-muted small">Nobody has this role.</div>
      <ul v-else class="list-group">
        <li v-for="assignment in assignedUsers" :key="assignment.id" class="list-group-item d-flex justify-content-between">
          <span>
            <RouterLink :to="'/admin/users/user_edit/' + assignment.user_id">{{ assignment.username }}</RouterLink>
            <span v-if="assignment.competition_name" class="text-muted"> in {{ assignment.competition_name }}</span>
          </span>
          <span class="text-muted small">
            <template v-if="assignment.granted_by_username">granted by {{ assignment.granted_by_username }}</template>
            <template v-if="assignment.created_at"> on {{ formatDate(assignment.created_at) }}</template>
          </span>
        </li>
      </ul>
    </div>

    <div class="d-flex justify-content-end mt-3 mb-4">
      <button class="btn btn-outline-dark" @click="router.back()">Go Back</button>
    </div>
  </div>
</template>
