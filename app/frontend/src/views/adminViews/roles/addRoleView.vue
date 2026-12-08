<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { apiClient, PermissionResponse, CreateRoleRequest } from '@/services/api';
import Button from 'primevue/button';
import { allowedInScope, groupByObjectType, objectTypeLabel, roleScopeOptions } from '@/utils/permissions';
import type { RoleScope } from '@/utils/permissions';

const router = useRouter();

const roleName = ref('');
const allPermissions = ref<PermissionResponse[]>([]);
const permissionGroups = computed(() => groupByObjectType(allPermissions.value));
const roleDescription = ref('');

const selectedPermissionIds = ref<number[]>([]);
const assignableScope = ref<RoleScope>('global');
// Selected permissions that a competition-only role can't hold; the backend refuses them.
const notAllowedSelected = computed(() => allPermissions.value
    .filter(p => selectedPermissionIds.value.includes(p.id) && !allowedInScope(p, assignableScope.value))
    .map(p => p.key));

onMounted(async () => {
    try {
        const response = await apiClient.permissions.list();
        if (!response.success) throw new Error(response.error.message || 'Unknown error');
        allPermissions.value = response.data;
    } catch (e) {
        showAlert('Could not load permissions.\n' + errorMessage(e), 'danger', 9000);
    }
});

const submit = async () => {
    try {
        if (!roleName.value.trim()) {
            showAlert('Role name is required.', 'danger');
            return;
        }
        if (notAllowedSelected.value.length) {
            showAlert('A competition role can\'t hold ' + notAllowedSelected.value.join(', ') + '. Remove them or change where the role is assigned.', 'danger', 9000);
            return;
        }
        const payload: CreateRoleRequest = {
            name: roleName.value,
            description: roleDescription.value || undefined,
            permissionIds: selectedPermissionIds.value,
            assignable_scope: assignableScope.value,
        };
        const response = await apiClient.roles.create(payload);
        if (!response.success) throw new Error(response.error.message || 'Unknown error');
        showAlert('Role "' + roleName.value + '" created successfully.', 'success');
        setTimeout(() => router.push('/admin/users/role'), 1000);
    } catch (e) {
        showAlert('Could not create role.\n' + errorMessage(e), 'danger', 9000);
    }
};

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

</script>

<template>
    <div class="container mt-3">
        <h3>Add Role</h3>
        <form @submit.prevent="submit" class="mt-3">
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Role Name</label>
                <div class="col-sm-9">
                    <input v-model="roleName" type="text" class="form-control" required placeholder="Role name" />
                </div>
            </div>
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Description</label>
                <div class="col-sm-9">
                    <textarea v-model="roleDescription" class="form-control" rows="2" maxlength="500" placeholder="What the role is for"></textarea>
                </div>
            </div>
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label" for="assignableScope">Assigned</label>
                <div class="col-sm-9">
                    <select id="assignableScope" v-model="assignableScope" class="form-select">
                        <option v-for="option in roleScopeOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
                    </select>
                    <div v-if="notAllowedSelected.length" class="form-text text-danger">
                        A competition role can't hold {{ notAllowedSelected.join(', ') }}.
                    </div>
                </div>
            </div>
          <div v-for="group in permissionGroups" :key="group.objectType" class="mb-3">
          <h6 class="text-muted mb-1">{{ objectTypeLabel(group.objectType) }}</h6>
          <div class="row row-cols-1 row-cols-md-2 row-cols-xl-3 g-2">
            <div v-for="permission in group.permissions" :key="permission.id" class="col">
              <div
                  class="d-flex align-items-center gap-2 p-2 border rounded"
                  :class="[isSelected(permission.id) ? 'border-success bg-success-subtle' : 'border-secondary-subtle',
                    { 'opacity-50': !allowedInScope(permission, assignableScope) }]"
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
                  <span class="d-block text-muted" style="font-size: 0.7rem">{{ permission.key }}<span v-if="!permission.scopable" class="badge text-bg-light border ms-1">global only</span></span>
                </div>
              </div>
            </div>
          </div>
          </div>
            <div class="d-flex justify-content-end gap-2 mb-4">
                <button type="button" class="btn btn-outline-dark" @click="router.back()">Cancel</button>
                <Button label="Create" type="submit" />
            </div>
        </form>
    </div>
</template>
