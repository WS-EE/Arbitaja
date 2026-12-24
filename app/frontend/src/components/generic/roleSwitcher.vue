<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { refreshAfterRoleChange } from '@/composables/useAuthRehydrate'
import { ref } from 'vue'
import { apiClient } from '@/services/api'
import { useUserStore } from '@/stores/userStore'

// DSD (spec 0005 phase 6): roles from dynamic separation-of-duties sets are off until switched
// on here, and a set allows only some of them on at once. Every other role is always active.
const store = useUserStore()
const isSaving = ref(false)

const isActive = (roleId: number) => store.activeRoleIds.includes(roleId)

const toggle = async (roleId: number) => {
  const wanted = isActive(roleId)
    ? store.activeRoleIds.filter(id => id !== roleId)
    : [...store.activeRoleIds, roleId]
  isSaving.value = true
  try {
    const response = await apiClient.auth.setActiveRoles(wanted)
    if (!response.success) {
      showAlert('Couldn\'t switch roles.\n' + response.error.message, 'danger', 9000)
      return
    }
    await refreshAfterRoleChange()
  } finally {
    isSaving.value = false
  }
}
</script>

<template>
  <div class="dropdown">
    <button class="btn nav-link dropdown-toggle" type="button" data-bs-toggle="dropdown"
            data-bs-auto-close="outside" aria-expanded="false" :disabled="isSaving">
      <i class="bi bi-person-badge me-1"></i>Roles
      <span class="badge text-bg-secondary ms-1">{{ store.activeRoleIds.length }}/{{ store.switchableRoles.length }}</span>
    </button>
    <ul class="dropdown-menu dropdown-menu-end p-2" style="min-width: 14rem">
      <li class="small text-muted mb-1">Switch roles on for this session. Some can't be on together.</li>
      <li v-for="role in store.switchableRoles" :key="role.id" class="form-check">
        <!-- Let the confirmed session set the checkbox, even when the server refuses a switch. -->
        <input class="form-check-input" type="checkbox" :id="'active-role-' + role.id"
               :checked="isActive(role.id)" :disabled="isSaving" @click.prevent="toggle(role.id)" />
        <label class="form-check-label" :for="'active-role-' + role.id">{{ role.name }}</label>
      </li>
    </ul>
  </div>
</template>
