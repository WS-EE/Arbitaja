<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import type { BuiltinAgentServerResponse, BuiltinCompetitionChoiceResponse, BuiltinSecretKind } from '@/services/api'
import { formatDateTime } from '@/utils/format'
import DataTable from '@/components/generic/table/DataTable.vue'
import BuiltinSecretField from '@/components/generic/competitions/checks/builtin/builtinSecretField.vue'

/**
 * Admin → System → Built-in agent (spec 0042, MANAGE_BUILTIN_AGENT): whether the Server Built-in Agent runs, its host key
 * checking, the server's default login and default jump login, and which competitions may use them (off by
 * default). Each competition sets its own logins on its Agents tab. Answers 404 while BUILTIN_AGENT_ENABLED is off.
 */
const data = ref<BuiltinAgentServerResponse>()
/** Why the settings didn't load, shown in the page: also "isn't turned on" while BUILTIN_AGENT_ENABLED is off. */
const loadError = ref('')
const form = ref({ hostKeyChecking: 'accept-new', user: '', port: '' as number | '', jumpUser: '', jumpPort: '' as number | '' })

const load = async () => {
    const response = await apiClient.scoring.builtinAgent.server()
    if (!response.success) {
        loadError.value = response.error.message
        return
    }
    loadError.value = ''
    data.value = response.data
    form.value = {
        hostKeyChecking: response.data.host_key_checking,
        user: response.data.default_login.user ?? '', port: response.data.default_login.port ?? '',
        jumpUser: response.data.default_jump_login.user ?? '', jumpPort: response.data.default_jump_login.port ?? '',
    }
}
onMounted(load)

const save = async () => {
    const f = form.value
    const response = await apiClient.scoring.builtinAgent.updateServer({
        host_key_checking: f.hostKeyChecking,
        default_login: { user: f.user.trim() || undefined, port: f.port === '' ? undefined : Number(f.port) },
        default_jump_login: { user: f.jumpUser.trim() || undefined, port: f.jumpPort === '' ? undefined : Number(f.jumpPort) },
    })
    if (!response.success) {
        showAlert("Couldn't save the settings.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Settings saved.', 'success')
    await load()
}

const setSecret = (jump: boolean, kind: BuiltinSecretKind) => async (value: string) => {
    const response = await apiClient.scoring.builtinAgent.setServerSecret({ jump, kind, value })
    if (!response.success) {
        showAlert(`Couldn't save the ${kind === 'private_key' ? 'private key' : 'password'}.\n` + response.error.message, 'danger', 9000)
        return false
    }
    await load()
    return true
}

const removeSecret = (jump: boolean, kind: BuiltinSecretKind) => async () => {
    const response = await apiClient.scoring.builtinAgent.removeServerSecret(jump, kind)
    if (!response.success) {
        showAlert("Couldn't remove it.\n" + response.error.message, 'danger', 9000)
        return false
    }
    await load()
    return true
}

const toggle = async (competition: BuiltinCompetitionChoiceResponse) => {
    const response = await apiClient.scoring.builtinAgent.setUseServerLogins(competition.competition_id, !competition.use_server_logins)
    if (!response.success) {
        showAlert("Couldn't change the competition.\n" + response.error.message, 'danger', 9000)
        return
    }
    await load()
}
</script>

<template>
    <div class="container py-3">
        <h2>Built-in agent</h2>
        <div v-if="loadError" class="alert alert-secondary">
            {{ loadError }}
            <div class="small mt-1">An operator turns it on with BUILTIN_AGENT_ENABLED=true and the Compose profile agent.</div>
        </div>
        <template v-else-if="data">
            <p class="text-muted">
                Arbitaja runs this scoring agent on its own server, for every competition. It runs checks only where it is
                the default agent, some competitors' agent or named by a check. Each competition sets its SSH logins on its
                Agents tab; the default logins here apply only to the competitions allowed below.
            </p>
            <div class="card mb-3"><div class="card-body">
                <h5>Status</h5>
                <p class="mb-0">
                    Last seen {{ formatDateTime(data.last_seen_at) }}<template v-if="data.agent_version">, {{ data.agent_version }}</template>.
                    <span class="text-muted">Most recent poll over every competition; serving {{ data.enabled_count }} of {{ data.competition_count }} live competitions.</span>
                </p>
                <p v-if="!data.last_seen_at" class="small text-warning-emphasis mb-0">
                    It has never polled: check that the agent container runs (docker compose --profile agent).
                </p>
            </div></div>

            <div class="card mb-3"><div class="card-body">
                <h5>Settings</h5>
                <form class="row g-2" @submit.prevent="save">
                    <div class="col-md-4">
                        <label class="form-label small mb-0" for="server-hkc">Host key checking</label>
                        <select id="server-hkc" v-model="form.hostKeyChecking" class="form-select form-select-sm">
                            <option value="accept-new">accept-new: learn a new host's key, refuse a changed one</option>
                            <option value="strict">strict: only keys a competition entered</option>
                            <option value="off">off: accept any key (not recommended)</option>
                        </select>
                        <div class="form-text">Competitions may choose strict or accept-new for themselves.</div>
                    </div>
                    <div class="col-12"></div>
                    <div class="col-md-3">
                        <label class="form-label small mb-0" for="server-user">Default login: user</label>
                        <input id="server-user" v-model="form.user" class="form-control form-control-sm" />
                    </div>
                    <div class="col-md-2">
                        <label class="form-label small mb-0" for="server-port">Port</label>
                        <input id="server-port" v-model="form.port" type="number" min="1" max="65535" class="form-control form-control-sm" placeholder="22" />
                    </div>
                    <div class="col-md-3">
                        <label class="form-label small mb-0" for="server-jump-user">Default jump login: user</label>
                        <input id="server-jump-user" v-model="form.jumpUser" class="form-control form-control-sm" />
                    </div>
                    <div class="col-md-2">
                        <label class="form-label small mb-0" for="server-jump-port">Port</label>
                        <input id="server-jump-port" v-model="form.jumpPort" type="number" min="1" max="65535" class="form-control form-control-sm" placeholder="22" />
                    </div>
                    <div class="col-12"><button type="submit" class="btn btn-sm btn-primary">Save settings</button></div>
                </form>
                <DataTable class="mt-3">
                    <thead><tr><th>Login</th><th>Private key</th><th>Password</th></tr></thead>
                    <tbody>
                        <tr>
                            <td>Default login</td>
                            <td><BuiltinSecretField :info="data.default_login.private_key" kind="private_key"
                                                    :save="setSecret(false, 'private_key')" :remove="removeSecret(false, 'private_key')" /></td>
                            <td><BuiltinSecretField :info="data.default_login.password" kind="password"
                                                    :save="setSecret(false, 'password')" :remove="removeSecret(false, 'password')" /></td>
                        </tr>
                        <tr>
                            <td>Default jump login</td>
                            <td><BuiltinSecretField :info="data.default_jump_login.private_key" kind="private_key"
                                                    :save="setSecret(true, 'private_key')" :remove="removeSecret(true, 'private_key')" /></td>
                            <td><BuiltinSecretField :info="data.default_jump_login.password" kind="password"
                                                    :save="setSecret(true, 'password')" :remove="removeSecret(true, 'password')" /></td>
                        </tr>
                    </tbody>
                </DataTable>
                <p v-if="data.updated_at" class="small text-muted mb-0">Last changed {{ formatDateTime(data.updated_at) }}<template v-if="data.updated_by"> by {{ data.updated_by }}</template>.</p>
            </div></div>

            <div class="card mb-3"><div class="card-body">
                <h5>Competitions allowed to use the default logins</h5>
                <DataTable>
                    <thead><tr><th>Competition</th><th>Default logins</th><th></th></tr></thead>
                    <tbody>
                        <tr v-if="!data.competitions.length"><td colspan="3" class="text-muted">No competitions.</td></tr>
                        <tr v-for="c in data.competitions" :key="c.competition_id">
                            <td>{{ c.name }} <span v-if="c.archived" class="badge text-bg-secondary">archived</span></td>
                            <td>{{ c.use_server_logins ? 'allowed' : 'not allowed' }}</td>
                            <td class="text-end text-nowrap">
                                <button v-if="!c.archived" type="button" class="btn btn-sm btn-outline-secondary" @click="toggle(c)">
                                    {{ c.use_server_logins ? 'Stop' : 'Allow' }}</button>
                            </td>
                        </tr>
                    </tbody>
                </DataTable>
            </div></div>
        </template>
    </div>
</template>
