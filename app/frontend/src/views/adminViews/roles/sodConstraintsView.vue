<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
import DataTable from '@/components/generic/table/DataTable.vue'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { computed, onMounted, ref } from 'vue'
import { apiClient } from '@/services/api'
import type { RoleResponse, SodConstraintRequest, SodConstraintResponse } from '@/services/api'
import { useUserStore } from '@/stores/userStore'

// Separation of duties (spec 0005 phase 6): static sets limit which roles one user may hold,
// dynamic sets which roles one session may have switched on.
const store = useUserStore()
const canManage = computed(() => store.hasPrivilege('MANAGE_SOD_CONSTRAINTS'))

const constraints = ref<SodConstraintResponse[]>([])
const roles = ref<RoleResponse[]>([])
const isLoading = ref(true)

const emptyForm = (): SodConstraintRequest & { id: number | null } =>
  ({ id: null, name: '', kind: 'static', cardinality: 2, role_ids: [] })
const form = ref(emptyForm())

const load = async () => {
  isLoading.value = true
  const [list, roleList] = await Promise.all([apiClient.sodConstraints.list(), apiClient.roles.list({ size: 500 })])
  isLoading.value = false
  if (!list.success) {
    showAlert('Couldn\'t load the separation-of-duties sets.\n' + list.error.message, 'danger', 9000)
    return
  }
  constraints.value = list.data
  if (roleList.success) roles.value = roleList.data.content
}

const edit = (constraint: SodConstraintResponse) => {
  form.value = {
    id: constraint.id,
    name: constraint.name,
    kind: constraint.kind,
    cardinality: constraint.cardinality,
    role_ids: constraint.roles.map(r => r.id),
  }
}

const save = async () => {
  const { id, ...payload } = form.value
  const response = id === null
    ? await apiClient.sodConstraints.create(payload)
    : await apiClient.sodConstraints.update(id, payload)
  if (!response.success) {
    showAlert('Couldn\'t save the set.\n' + response.error.message, 'danger', 9000)
    return
  }
  showAlert(`Set "${response.data.name}" saved.`, 'success')
  form.value = emptyForm()
  await load()
}

const remove = async (constraint: SodConstraintResponse) => {
  if (!(await confirm({ title: 'Delete the set', message: `Delete the set "${constraint.name}"?`, confirmLabel: 'Delete', variant: 'danger' }))) return
  const response = await apiClient.sodConstraints.delete(constraint.id)
  if (!response.success) {
    showAlert('Couldn\'t delete the set.\n' + response.error.message, 'danger', 9000)
    return
  }
  await load()
}

onMounted(load)
</script>

<template>
  <div class="container mt-3">
    <h3>Separation of duties</h3>
    <p class="text-muted">
      A <strong>static</strong> set stops one user from holding the given number of its roles (inherited roles count).
      A <strong>dynamic</strong> set lets them hold the roles, but not have that many switched on at once: they pick
      the active ones with <strong>Roles</strong> in the top bar. Sets count per competition, and global roles count everywhere.
    </p>

    <div v-if="isLoading" class="text-center p-4">Loading...</div>
    <DataTable v-else>
      <thead>
        <tr><th>Name</th><th>Kind</th><th>Limit</th><th>Roles</th><th v-if="canManage"></th></tr>
      </thead>
      <tbody>
        <tr v-if="constraints.length === 0"><td colspan="5" class="text-muted">No sets.</td></tr>
        <tr v-for="constraint in constraints" :key="constraint.id">
          <td>{{ constraint.name }}</td>
          <td><span class="badge" :class="constraint.kind === 'static' ? 'text-bg-primary' : 'text-bg-info'">{{ constraint.kind }}</span></td>
          <td>fewer than {{ constraint.cardinality }}</td>
          <td>{{ constraint.roles.map(r => r.name).join(', ') }}</td>
          <td v-if="canManage" class="text-end">
            <button class="btn btn-sm btn-outline-dark me-1" @click="edit(constraint)">Edit</button>
            <button class="btn btn-sm btn-outline-danger" @click="remove(constraint)">Delete</button>
          </td>
        </tr>
      </tbody>
    </DataTable>

    <form v-if="canManage" class="border rounded p-3 mb-4" @submit.prevent="save">
      <h5>{{ form.id === null ? 'New set' : 'Edit set' }}</h5>
      <div class="row g-2 mb-2">
        <div class="col-md-5">
          <label class="form-label" for="sodName">Name</label>
          <input id="sodName" v-model="form.name" class="form-control" required />
        </div>
        <div class="col-md-4">
          <label class="form-label" for="sodKind">Kind</label>
          <select id="sodKind" v-model="form.kind" class="form-select">
            <option value="static">static: per user</option>
            <option value="dynamic">dynamic: per session</option>
          </select>
        </div>
        <div class="col-md-3">
          <label class="form-label" for="sodCardinality">Too many at</label>
          <input id="sodCardinality" v-model.number="form.cardinality" type="number" min="2" class="form-control" required />
        </div>
      </div>
      <div class="d-flex flex-wrap gap-3 mb-3">
        <div v-for="role in roles" :key="role.id" class="form-check">
          <input class="form-check-input" type="checkbox" :id="'sod-role-' + role.id" :value="role.id" v-model="form.role_ids" />
          <label class="form-check-label" :for="'sod-role-' + role.id">{{ role.name }}</label>
        </div>
      </div>
      <div class="d-flex gap-2">
        <button type="submit" class="btn btn-success">Save</button>
        <button v-if="form.id !== null" type="button" class="btn btn-outline-dark" @click="form = emptyForm()">Cancel</button>
      </div>
    </form>
  </div>
</template>
