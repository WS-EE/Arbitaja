<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { confirm } from '@/composables/useConfirm'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import type { BuiltinAgentCompetitionResponse, BuiltinEffectiveLoginResponse, BuiltinHostKeyResponse,
    BuiltinLoginResponse, BuiltinSecretKind } from '@/services/api'
import { formatDateTime } from '@/utils/format'
import DataTable from '@/components/generic/table/DataTable.vue'
import BuiltinSecretField from './builtinSecretField.vue'

/**
 * The Server Built-in Agent's SSH logins and host keys in one competition (spec 0042), on the Agents tab with
 * MANAGE_SCORING_AGENTS. Logins merge from least to most specific: the server's default (only if the admins
 * allow this competition), the competition's default, the host's own; the table shows what the agent will use
 * for each host. Secrets are write-only (builtinSecretField).
 */
const props = defineProps<{ competitionId: number; archived: boolean }>()

const data = ref<BuiltinAgentCompetitionResponse>()
const hostKeys = ref<BuiltinHostKeyResponse[]>([])
const loaded = ref(false)

type Row = { hostId: number | null; jump: boolean; title: string; user: string; port: number | ''
    login?: BuiltinLoginResponse; used?: BuiltinEffectiveLoginResponse }
const rows = ref<Row[]>([])
const hostKeyChecking = ref('')
const newKey = ref({ hostName: '', key: '' })

const noSecret = { set: false }

const load = async () => {
    const [logins, keys] = await Promise.all([
        apiClient.scoring.builtinAgent.logins(props.competitionId),
        apiClient.scoring.builtinAgent.hostKeys(props.competitionId),
    ])
    if (!logins.success) {
        showAlert("Couldn't load the built-in agent's logins.\n" + logins.error.message, 'danger', 9000)
        return
    }
    data.value = logins.data
    hostKeyChecking.value = logins.data.host_key_checking ?? ''
    const find = (hostId: number | null, jump: boolean) =>
        logins.data.logins.find(l => (l.host_id ?? null) === hostId && l.jump === jump)
    const row = (hostId: number | null, jump: boolean, title: string, used?: BuiltinEffectiveLoginResponse): Row => {
        const login = find(hostId, jump)
        return { hostId, jump, title, user: login?.user ?? '', port: login?.port ?? '', login, used }
    }
    rows.value = [row(null, false, 'Competition default'), row(null, true, 'Competition default jump')]
    for (const host of logins.data.hosts) {
        rows.value.push(row(host.host_id, false, host.name, host.target))
        if (host.has_jump) rows.value.push(row(host.host_id, true, `${host.name} (jump host)`, host.jump))
    }
    if (keys.success) hostKeys.value = keys.data
    loaded.value = true
}
onMounted(load)

const missing = computed(() => rows.value.filter(r => r.used?.missing))

const usedText = (used?: BuiltinEffectiveLoginResponse) => {
    if (!used) return ''
    const parts: string[] = []
    if (used.user) parts.push(`${used.user} (${used.user_from})`)
    if (used.port) parts.push(`port ${used.port} (${used.port_from})`)
    if (used.key_from) parts.push(`key of ${used.key_from}`)
    if (used.password) parts.push(`password of ${used.password_from}`)
    return parts.join(', ')
}

const save = async () => {
    const response = await apiClient.scoring.builtinAgent.updateLogins(props.competitionId, {
        host_key_checking: hostKeyChecking.value || undefined,
        logins: rows.value.map(r => ({ host_id: r.hostId ?? undefined, jump: r.jump, user: r.user.trim() || undefined,
            port: r.port === '' ? undefined : Number(r.port) })),
    })
    if (!response.success) {
        showAlert("Couldn't save the logins.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Logins saved.', 'success')
    await load()
}

const setSecret = (row: Row, kind: BuiltinSecretKind) => async (value: string) => {
    const response = await apiClient.scoring.builtinAgent.setSecret(props.competitionId,
        { host_id: row.hostId ?? undefined, jump: row.jump, kind, value })
    if (!response.success) {
        showAlert(`Couldn't save the ${kind === 'private_key' ? 'private key' : 'password'}.\n` + response.error.message, 'danger', 9000)
        return false
    }
    await load()
    return true
}

const removeSecret = (row: Row, kind: BuiltinSecretKind) => async () => {
    const response = await apiClient.scoring.builtinAgent.removeSecret(props.competitionId, row.hostId, row.jump, kind)
    if (!response.success) {
        showAlert("Couldn't remove it.\n" + response.error.message, 'danger', 9000)
        return false
    }
    await load()
    return true
}

const addHostKey = async () => {
    const response = await apiClient.scoring.builtinAgent.addHostKey(props.competitionId, newKey.value.hostName.trim(), newKey.value.key.trim())
    if (!response.success) {
        showAlert("Couldn't add the host key.\n" + response.error.message, 'danger', 9000)
        return
    }
    newKey.value = { hostName: '', key: '' }
    await load()
}

const removeHostKey = async (key: BuiltinHostKeyResponse) => {
    const learned = key.source === 'learned'
    if (!(await confirm({
        title: learned ? 'Forget the host key' : 'Remove the host key',
        message: learned
            ? `Forget the key the agent learned for ${key.host_name}? Under accept-new it learns the key again on its next connection.`
            : `Remove the key entered for ${key.host_name}?`,
        confirmLabel: learned ? 'Forget' : 'Remove', variant: 'warning' }))) return
    const response = await apiClient.scoring.builtinAgent.removeHostKey(props.competitionId, key.host_name, key.fingerprint)
    if (!response.success) {
        showAlert("Couldn't remove the host key.\n" + response.error.message, 'danger', 9000)
        return
    }
    await load()
}
</script>

<template>
    <div class="card mb-3">
        <div class="card-body">
            <h5>Server Built-in Agent: SSH logins</h5>
            <p class="small text-muted">
                The built-in agent runs on the Arbitaja server. For each target host it logs in with the host's own login,
                else the competition's default<template v-if="data?.use_server_logins">, else the server's default (the
                admins allow this competition to use it)</template>. Private keys and passwords are never shown again.
            </p>
            <template v-if="loaded && data">
                <div v-if="missing.length" class="alert alert-warning py-2 small">
                    No usable login for: {{ missing.map(r => r.title).join(', ') }}. Its ssh checks report an error.
                </div>
                <div class="row g-2 mb-2">
                    <div class="col-md-4">
                        <label class="form-label small mb-0" for="builtin-hkc">Host key checking</label>
                        <select id="builtin-hkc" v-model="hostKeyChecking" class="form-select form-select-sm" :disabled="archived">
                            <option value="">The server's ({{ data.server_host_key_checking }})</option>
                            <option value="accept-new">accept-new: learn a new host's key, refuse a changed one</option>
                            <option value="strict">strict: only keys listed below</option>
                        </select>
                    </div>
                </div>
                <DataTable>
                    <thead>
                        <tr><th>Login</th><th>User</th><th>Port</th><th>Private key</th><th>Password</th><th>The agent uses</th></tr>
                    </thead>
                    <tbody>
                        <tr v-for="row in rows" :key="`${row.hostId}-${row.jump}`">
                            <td>{{ row.title }}</td>
                            <td><input v-model="row.user" class="form-control form-control-sm" :disabled="archived"
                                       :aria-label="`User for ${row.title}`" style="min-width: 7rem" /></td>
                            <td><input v-model="row.port" type="number" min="1" max="65535" class="form-control form-control-sm"
                                       :disabled="archived" :aria-label="`Port for ${row.title}`" style="width: 6rem" placeholder="22" /></td>
                            <td><BuiltinSecretField :info="row.login?.private_key ?? noSecret" kind="private_key" :disabled="archived"
                                                    :save="setSecret(row, 'private_key')" :remove="removeSecret(row, 'private_key')" /></td>
                            <td><BuiltinSecretField :info="row.login?.password ?? noSecret" kind="password" :disabled="archived"
                                                    :save="setSecret(row, 'password')" :remove="removeSecret(row, 'password')" /></td>
                            <td class="small">
                                <template v-if="row.used">
                                    <span v-if="row.used.missing" class="text-danger">{{ row.used.missing }}</span>
                                    <span v-else>{{ usedText(row.used) }}</span>
                                </template>
                                <span v-else class="text-muted">used by hosts without their own</span>
                            </td>
                        </tr>
                    </tbody>
                </DataTable>
                <button v-if="!archived" type="button" class="btn btn-sm btn-primary mb-3" @click="save">Save users, ports and host key checking</button>

                <h6>Known host keys</h6>
                <DataTable>
                    <thead><tr><th>Host</th><th>Type</th><th>Fingerprint</th><th>Source</th><th></th></tr></thead>
                    <tbody>
                        <tr v-if="!hostKeys.length"><td colspan="5" class="text-muted">None yet.</td></tr>
                        <tr v-for="key in hostKeys" :key="key.host_name + key.fingerprint">
                            <td>{{ key.host_name }}</td>
                            <td>{{ key.key_type }}</td>
                            <td><code>{{ key.fingerprint }}</code></td>
                            <td class="small">
                                <template v-if="key.source === 'learned'">learned</template>
                                <template v-else>entered {{ formatDateTime(key.added_at) }}<template v-if="key.added_by">, {{ key.added_by }}</template></template>
                            </td>
                            <td class="text-end text-nowrap">
                                <button v-if="!archived" type="button" class="btn btn-sm btn-outline-secondary" @click="removeHostKey(key)">
                                    {{ key.source === 'learned' ? 'Forget' : 'Remove' }}</button>
                            </td>
                        </tr>
                    </tbody>
                </DataTable>
                <form v-if="!archived" class="row g-2" @submit.prevent="addHostKey">
                    <div class="col-md-3">
                        <label class="form-label small mb-0" for="builtin-key-host">Host</label>
                        <input id="builtin-key-host" v-model="newKey.hostName" class="form-control form-control-sm" placeholder="10.0.7.10" required />
                        <div class="form-text">As the agent connects to it: an address, or [address]:port.</div>
                    </div>
                    <div class="col-md-7">
                        <label class="form-label small mb-0" for="builtin-key-value">Public host key</label>
                        <input id="builtin-key-value" v-model="newKey.key" class="form-control form-control-sm font-monospace" placeholder="ssh-ed25519 AAAA…" required />
                        <div class="form-text">A line printed by <code>ssh-keyscan</code>, or the host's .pub file. Needed for strict checking.</div>
                    </div>
                    <div class="col-md-2 d-flex align-items-start pt-3">
                        <button type="submit" class="btn btn-sm btn-outline-primary mt-1">Add host key</button>
                    </div>
                </form>
            </template>
        </div>
    </div>
</template>
