<script setup lang="ts">
import DataTable from '@/components/generic/table/DataTable.vue'
import { computed, onMounted, ref } from 'vue'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { apiClient } from '@/services/api'
import type { ApiKeyResponse, ApiKeySettingsResponse, CompetitionResponse, CreateApiKeyRequest } from '@/services/api'

/**
 * Personal API keys of one user (spec 0005 phase 3).
 * Without userId it shows the logged-in user's own keys (/v2/user/me/api-keys);
 * with userId it is the admin view of that user's keys (needs MANAGE_API_KEYS).
 * The secret is shown once, right after creating; the backend never returns it again.
 */
const props = defineProps<{
  userId?: number
  canCreate: boolean
}>()

const keys = ref<ApiKeyResponse[]>([])
const settings = ref<ApiKeySettingsResponse>()
const competitions = ref<CompetitionResponse[]>([])

const newName = ref('')
const newCompetitionId = ref<number | ''>('')
const newExpiryDate = ref('')
const createdSecret = ref('')
const createdKeyName = ref('')

const toDateInput = (date: Date) => date.toISOString().slice(0, 10)
const daysFromNow = (days: number) => toDateInput(new Date(Date.now() + days * 24 * 60 * 60 * 1000))
const defaultExpiryDate = computed(() => settings.value ? daysFromNow(settings.value.default_lifetime_days) : '')
const minExpiryDate = computed(() => daysFromNow(1))
const maxExpiryDate = computed(() => settings.value ? daysFromNow(settings.value.max_lifetime_days) : '')

const activeKeys = computed(() => keys.value.filter((key) => key.state === 'ACTIVE'))
const inactiveKeys = computed(() => keys.value.filter((key) => key.state !== 'ACTIVE'))

const load = async () => {
  const response = props.userId === undefined
    ? await apiClient.apiKeys.listOwn()
    : await apiClient.apiKeys.listForUser(props.userId)
  if (!response.success) {
    showAlert("Couldn't load API keys.\n" + response.error.message, 'danger', 9000)
    return
  }
  keys.value = response.data
}

onMounted(async () => {
  await load()
  if (!props.canCreate) return
  const settingsResponse = await apiClient.apiKeys.settings()
  if (settingsResponse.success) {
    settings.value = settingsResponse.data
    newExpiryDate.value = defaultExpiryDate.value
  }
  // The competition list is only for the optional limit; without it every key is unlimited.
  const competitionsResponse = await apiClient.competitions.list({ size: 200, sort: 'id,desc' })
  if (competitionsResponse.success) competitions.value = competitionsResponse.data.content
})

const createKey = async () => {
  if (!newName.value.trim()) {
    showAlert('Give the key a name that says what it is for.', 'warning', 6000)
    return
  }
  const payload: CreateApiKeyRequest = { name: newName.value.trim() }
  if (newCompetitionId.value !== '') payload.competition_id = newCompetitionId.value
  // Midnight of the chosen day, so the latest offered day is within the maximum lifetime.
  if (newExpiryDate.value && newExpiryDate.value !== defaultExpiryDate.value) {
    payload.expires_at = new Date(newExpiryDate.value + 'T00:00:00').toISOString()
  }
  try {
    const response = props.userId === undefined
      ? await apiClient.apiKeys.createOwn(payload)
      : await apiClient.apiKeys.createForUser(props.userId, payload)
    if (!response.success) throw new Error(response.error.message)
    createdSecret.value = response.data.secret
    createdKeyName.value = response.data.key.name
    newName.value = ''
    newCompetitionId.value = ''
    newExpiryDate.value = defaultExpiryDate.value
    await load()
  } catch (error) {
    showAlert("Couldn't create the key.\n" + errorMessage(error), 'danger', 9000)
  }
}

const revokeKey = async (key: ApiKeyResponse) => {
  if (!confirm(`Revoke the key "${key.name}"? Scripts using it stop working at once.`)) return
  const response = props.userId === undefined
    ? await apiClient.apiKeys.revokeOwn(key.id)
    : await apiClient.apiKeys.revokeForUser(props.userId, key.id)
  if (!response.success) {
    showAlert("Couldn't revoke the key.\n" + response.error.message, 'danger', 9000)
    return
  }
  showAlert('Key revoked.', 'success')
  await load()
}

const copySecret = async () => {
  try {
    await navigator.clipboard.writeText(createdSecret.value)
    showAlert('Key copied.', 'success')
  } catch {
    showAlert('Copying failed; select the key and copy it by hand.', 'warning', 6000)
  }
}

const formatDate = (value?: string) => value ? new Date(value).toLocaleDateString() : '—'
</script>

<template>
  <div v-if="canCreate || keys.length > 0" class="card mt-4">
    <div class="card-body">
      <h5 class="card-title">API keys</h5>
      <p class="text-muted small mb-3">
        A key records points through <code>POST /api/v2/scoring/history</code> as
        {{ userId === undefined ? 'you' : 'this user' }}, and can't do anything else. Send it in the
        <code>X-API-KEY</code> header. Every key expires; create a new key before the old one does.
      </p>

      <div v-if="createdSecret" class="alert alert-warning">
        <div class="fw-semibold">Copy the key "{{ createdKeyName }}" now: it won't be shown again.</div>
        <div class="input-group mt-2">
          <input class="form-control font-monospace" :value="createdSecret" readonly @focus="($event.target as HTMLInputElement).select()" />
          <button class="btn btn-outline-dark" @click="copySecret"><i class="bi bi-clipboard"></i> Copy</button>
        </div>
        <button class="btn btn-sm btn-link px-0 mt-1" @click="createdSecret = ''">I have saved it</button>
      </div>

      <DataTable v-if="keys.length > 0">
        <thead>
          <tr>
            <th>Name</th>
            <th>Key</th>
            <th>Competition</th>
            <th>Expires</th>
            <th>Last used</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="key in [...activeKeys, ...inactiveKeys]" :key="key.id" :class="{ 'text-muted': key.state !== 'ACTIVE' }">
            <td>
              {{ key.name }}
              <div v-if="key.created_by_username && key.created_by_username !== key.owner_username" class="small text-muted">
                created by {{ key.created_by_username }}
              </div>
            </td>
            <td><code>{{ key.key_prefix }}…</code></td>
            <td>{{ key.competition_name ?? 'any' }}</td>
            <td>
              {{ formatDate(key.expires_at) }}
              <span v-if="key.state === 'ACTIVE' && key.expires_soon" class="badge text-bg-warning ms-1">expires soon</span>
              <span v-if="key.state === 'EXPIRED'" class="badge text-bg-secondary ms-1">expired</span>
              <span v-if="key.state === 'REVOKED'" class="badge text-bg-secondary ms-1">revoked</span>
            </td>
            <td>{{ formatDate(key.last_used_at) }}</td>
            <td class="text-end">
              <button v-if="key.state === 'ACTIVE'" class="btn btn-sm btn-outline-danger" @click="revokeKey(key)">Revoke</button>
            </td>
          </tr>
        </tbody>
      </DataTable>
      <p v-else class="text-muted small">No keys yet.</p>

      <form v-if="canCreate" class="row g-2 align-items-end" @submit.prevent="createKey">
        <div class="col-md-4">
          <label class="form-label small" for="apiKeyName">Name</label>
          <input id="apiKeyName" v-model="newName" class="form-control form-control-sm" maxlength="255" placeholder="What it is for, e.g. Ansible network checks" />
        </div>
        <div class="col-md-3">
          <label class="form-label small" for="apiKeyCompetition">Competition</label>
          <select id="apiKeyCompetition" v-model="newCompetitionId" class="form-select form-select-sm">
            <option value="">Any competition</option>
            <option v-for="competition in competitions" :key="competition.id" :value="competition.id">{{ competition.name }}</option>
          </select>
        </div>
        <div class="col-md-3">
          <label class="form-label small" for="apiKeyExpiry">Expires</label>
          <input id="apiKeyExpiry" v-model="newExpiryDate" type="date" class="form-control form-control-sm" :min="minExpiryDate" :max="maxExpiryDate" />
        </div>
        <div class="col-md-2">
          <button type="submit" class="btn btn-sm btn-primary w-100">Create key</button>
        </div>
      </form>
    </div>
  </div>
</template>
