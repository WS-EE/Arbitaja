<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { onMounted, ref } from 'vue'
import { DateTime } from 'luxon'
import { apiClient, SchoolResponse } from '@/services/api'
import type { SignupResponse } from '@/services/api'
import { usePagedList } from '@/composables/usePagedList'
import PaginationControls from '@/components/generic/PaginationControls.vue'
import DataTable from '@/components/generic/table/DataTable.vue'
import SortHeader from '@/components/generic/table/SortHeader.vue'
import approveModal from './userApproveModal.vue'

const schools = ref<SchoolResponse[]>([])
// The signup the Accept or Decline dialog acts on.
const selected = ref<SignupResponse | null>(null)
const formatDate = (iso?: string) => (iso ? DateTime.fromISO(iso).toFormat('dd MMM yyyy HH:mm') : '—')

const { items: signupUsers, search, page, pageSize, totalElements, totalPages, isLoading, error,
        sortField, sortDir, load, onSearchInput, goToPage, setSort } =
    usePagedList<SignupResponse>((params) => apiClient.users.signupList(params), 'username,asc')

const getSchools = async () => {
  try {
    const response = await apiClient.schools.list({ size: 500 })
    if (!response.success) throw new Error(response.error.message || 'Unknown error')
    schools.value = response.data.content
  } catch (error) {
    showAlert('Couldn\'t get schools.\n' + errorMessage(error), 'danger', 9000)
  }
}

const onApproveSignupUser = async () => {
  await load()
}

onMounted(async () => {
  try {
    await load()
    await getSchools()
  } catch (err) {
    showAlert('Something went wrong.\n' + errorMessage(err), 'danger', 9000)
  }
})
</script>

<template>
  <div class="container">
    <div class="row mb-3 mt-2">
      <div class="col">
        <h3>Signup Requests</h3>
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
    <DataTable v-else>
      <thead>
        <tr>
          <SortHeader field="username" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Username</SortHeader>
          <SortHeader field="personalData.fullName" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Full name</SortHeader>
          <SortHeader field="createdAt" :sort-field="sortField" :sort-dir="sortDir" @sort="setSort">Submitted</SortHeader>
          <th scope="col"></th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="user in signupUsers" :key="user.userId">
          <td class="fw-semibold">{{ user.username }}</td>
          <td>{{ user.fullName }}</td>
          <td class="small">{{ formatDate(user.createdAt) }}</td>
          <td class="text-end text-nowrap">
            <button @click="selected = user" type="button" class="me-1 btn btn-success btn-sm" data-bs-toggle="modal" data-bs-target="#ApproveModal">Accept</button>
            <button @click="selected = user" type="button" class="btn btn-danger btn-sm" data-bs-toggle="modal" data-bs-target="#DeleteModal">Decline</button>
          </td>
        </tr>
        <tr v-if="!signupUsers.length"><td colspan="4" class="text-center text-muted">No signup requests.</td></tr>
      </tbody>
    </DataTable>
    <approveModal :user="selected" :schools="schools" @approveSignupUser="onApproveSignupUser" />

    <PaginationControls
      :page="page"
      :total-pages="totalPages"
      :total-elements="totalElements"
      :page-size="pageSize"
      @go-to-page="goToPage"
      @update:page-size="pageSize = $event"
    />
  </div>
</template>
