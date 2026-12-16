<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
import OneTimeSecret from '@/components/generic/OneTimeSecret.vue'
import { useCopyText } from '@/composables/useCopyText'
import { formatDateTime } from '@/utils/format'
import DataTable from '@/components/generic/table/DataTable.vue'
import { computed, onMounted, ref } from 'vue'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import type { CompetitionResponse, CompetitorVariablesResponse, ScoringAgentResponse } from '@/services/api'
import { API_BASE_URL } from '@/services/http'
import BuiltinAgentSetup from './builtin/builtinAgentSetup.vue'

/**
 * A competition's scoring agents and closing agent scoring (specs 0023, 0030), on the competition admin page
 * with MANAGE_SCORING_AGENTS in the competition. One form registers and edits an agent: its name (renaming
 * renames its account), round interval, concurrency, allowed addresses and the competitors whose default agent
 * it is. One agent is the competition's default. A new key is shown once, in a copy box like apiKeysCard's; it
 * is never stored here. Configuration shows a config.json for the agent, to copy or download: its server, and
 * an SSH login entry for every target host its checks use, left for the operator to fill in (SSH logins never
 * go through Arbitaja, decisions/0025). The Server Built-in Agent (spec 0042) runs on the Arbitaja server: it
 * can't be renamed, deleted, given a key or limited to addresses, and its SSH logins are set below the table
 * (builtinAgentSetup).
 */
const props = defineProps<{
    competitionId: number
    competition: CompetitionResponse
    closedAt?: string
}>()
const emit = defineEmits<{ (e: 'changed'): void }>()

const agents = ref<ScoringAgentResponse[]>([])
const competitors = ref<CompetitorVariablesResponse[]>([])
/** The agents named by a check (agent_mode agent), for the built-in agent's "Not used" hint. */
const namedByChecks = ref<number[]>([])
const shownKey = ref('')
const shownKeyAgent = ref('')
const configText = ref('')
const configAgent = ref('')

type AgentForm = { id: number; name: string; enabled: boolean; interval: number | ''; concurrency: number | '';
    addresses: string; competitorIds: number[] }
const emptyForm = (): AgentForm => ({ id: 0, name: '', enabled: true, interval: 120, concurrency: 8, addresses: '',
    competitorIds: [] })
const form = ref<AgentForm>(emptyForm())

const load = async () => {
    const [response, variables, checks] = await Promise.all([
        apiClient.scoring.agents.list(props.competitionId),
        apiClient.scoring.checks.variables(props.competitionId),
        apiClient.scoring.checks.list(props.competitionId),
    ])
    if (!response.success) {
        showAlert("Couldn't load the agents.\n" + response.error.message, 'danger', 9000)
        return
    }
    agents.value = response.data
    if (variables.success) {
        competitors.value = variables.data
    }
    if (checks.success) {
        namedByChecks.value = checks.data.filter(c => c.agent_mode === 'agent' && c.agent_id !== undefined)
            .map(c => c.agent_id as number)
    }
}
onMounted(load)

const addresses = (text: string) => text.split(/[\s,]+/).map(a => a.trim()).filter(a => a)
const ended = computed(() => !!props.competition.end_time && new Date(props.competition.end_time).getTime() <= Date.now())
const defaultAgent = computed(() => agents.value.find(a => a.is_default))
const builtinAgent = computed(() => agents.value.find(a => a.builtin))
const editingBuiltin = computed(() => !!form.value.id && agents.value.find(a => a.id === form.value.id)?.builtin === true)
/** The built-in agent runs nothing until it is the default, some competitors' agent or named by a check. */
const unused = (agent: ScoringAgentResponse) => agent.builtin && !agent.is_default && !agent.competitor_ids.length
    && !namedByChecks.value.includes(agent.id)
const competitorName = (id: number) =>
    competitors.value.find(c => c.competitor_id === id)?.display_name ?? `Competitor ${id}`
/** The agent another agent already serves the competitor with, to show next to the checkbox. */
const otherAgentOf = (competitorId: number) => agents.value.find(a => a.id !== form.value.id
    && a.competitor_ids.includes(competitorId))

const edit = (agent: ScoringAgentResponse) => {
    form.value = { id: agent.id, name: agent.name, enabled: agent.enabled, interval: agent.round_interval_seconds,
        concurrency: agent.concurrency, addresses: agent.allowed_addresses.join(', '),
        competitorIds: [...agent.competitor_ids] }
}

const save = async () => {
    const f = form.value
    const builtin = editingBuiltin.value
    const payload = {
        // The built-in agent keeps its name and has no allowed addresses (spec 0042).
        name: builtin ? undefined : f.name.trim(),
        enabled: f.enabled,
        round_interval_seconds: f.interval === '' ? undefined : Number(f.interval),
        concurrency: f.concurrency === '' ? undefined : Number(f.concurrency),
        allowed_addresses: builtin ? undefined : addresses(f.addresses),
        competitor_ids: f.competitorIds,
    }
    if (f.id) {
        const response = await apiClient.scoring.agents.update(props.competitionId, f.id, payload)
        if (!response.success) {
            showAlert("Couldn't save the agent.\n" + response.error.message, 'danger', 9000)
            return
        }
        showAlert('Agent saved.', 'success')
    } else {
        const response = await apiClient.scoring.agents.register(props.competitionId, payload)
        if (!response.success) {
            showAlert("Couldn't register the agent.\n" + response.error.message, 'danger', 9000)
            return
        }
        shownKey.value = response.data.key.key
        shownKeyAgent.value = response.data.agent.name
    }
    form.value = emptyForm()
    await load()
    emit('changed')
}

const makeDefault = async (agent: ScoringAgentResponse) => {
    const response = await apiClient.scoring.agents.makeDefault(props.competitionId, agent.id)
    if (!response.success) {
        showAlert("Couldn't change the default agent.\n" + response.error.message, 'danger', 9000)
        return
    }
    await load()
    emit('changed')
}

const toggleEnabled = async (agent: ScoringAgentResponse) => {
    const response = await apiClient.scoring.agents.update(props.competitionId, agent.id, { enabled: !agent.enabled })
    if (!response.success) {
        showAlert("Couldn't change the agent.\n" + response.error.message, 'danger', 9000)
        return
    }
    await load()
    emit('changed')
}

const renew = async (agent: ScoringAgentResponse) => {
    if (!(await confirm({ title: 'New agent key', message: `Give ${agent.name} a new key? The old key stops working once the agent uses the new one.`, confirmLabel: 'New key', variant: 'warning' }))) return
    const response = await apiClient.scoring.agents.renewKey(props.competitionId, agent.id)
    if (!response.success) {
        showAlert("Couldn't renew the key.\n" + response.error.message, 'danger', 9000)
        return
    }
    shownKey.value = response.data.key
    shownKeyAgent.value = agent.name
    await load()
}

const remove = async (agent: ScoringAgentResponse) => {
    if (!(await confirm({ title: 'Delete the agent', message: `Delete the agent ${agent.name} with its account and keys?`, confirmLabel: 'Delete', variant: 'danger' }))) return
    const response = await apiClient.scoring.agents.remove(props.competitionId, agent.id)
    if (!response.success) {
        showAlert("Couldn't delete the agent.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Agent deleted.', 'success')
    if (form.value.id === agent.id) form.value = emptyForm()
    await load()
    emit('changed')
}

/** The agent's config.json: Arbitaja's address and a login entry per target host its ssh checks use. */
const showConfig = async (agent: ScoringAgentResponse) => {
    const [checks, hosts] = await Promise.all([
        apiClient.scoring.checks.list(props.competitionId),
        apiClient.scoring.checks.hosts(props.competitionId),
    ])
    if (!checks.success || !hosts.success) {
        showAlert("Couldn't load the checks for the configuration.", 'danger', 9000)
        return
    }
    // The same rule as the backend's ScoringCheck.runBy (decisions/0032.*).
    const defaultAgentId = defaultAgent.value?.id
    const forSomeCompetitor = competitors.value.some(c => (c.agent_id ?? defaultAgentId) === agent.id)
    const runsOn = (mode: string, agentId?: number) => {
        if (mode === 'agent') return agentId === agent.id
        if (mode === 'competition_default') return defaultAgentId === agent.id
        return forSomeCompetitor
    }
    const hostIds = new Set(checks.data.filter(c => c.transport === 'ssh' && c.target_host_id !== undefined
        && runsOn(c.agent_mode, c.agent_id)).map(c => c.target_host_id))
    const used = hosts.data.filter(h => hostIds.has(h.id)).sort((a, b) => a.name.localeCompare(b.name))
    const anyJump = used.some(h => h.jump_address)
    const sshHosts: Record<string, object> = {}
    for (const host of used) {
        sshHosts[host.name] = host.jump_address ? { user: '', jump: { user: '' } } : { user: '' }
    }
    const config = {
        server_url: new URL(API_BASE_URL.replace(/\/*$/, '/'), window.location.origin).toString(),
        api_key_file: '/etc/arbitaja-agent/key',
        known_hosts: '/var/lib/arbitaja-agent/known_hosts',
        host_key_checking: 'accept-new',
        ssh: {
            default: { user: '', identity_files: ['/etc/arbitaja-agent/ssh/id_ed25519'] },
            ...(anyJump ? { default_jump: { user: '', identity_files: ['/etc/arbitaja-agent/ssh/id_ed25519'] } } : {}),
            hosts: sshHosts,
        },
    }
    configText.value = JSON.stringify(config, null, 2) + '\n'
    configAgent.value = agent.name
}

const downloadConfig = () => {
    const blob = new Blob([configText.value], { type: 'application/json' })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = `arbitaja-agent-${configAgent.value}.json`
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}

const copy = useCopyText()

const close = async () => {
    if (!(await confirm({ title: 'Close agent scoring', message: 'Close agent scoring? Agents stop at their next poll and their outcomes are refused. You can reopen it.', confirmLabel: 'Close', variant: 'warning' }))) return
    const response = await apiClient.scoring.agents.closeScoring(props.competitionId)
    if (!response.success) {
        showAlert("Couldn't close agent scoring.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Agent scoring closed.', 'success')
    emit('changed')
}

const reopen = async () => {
    const response = await apiClient.scoring.agents.reopenScoring(props.competitionId)
    if (!response.success) {
        showAlert("Couldn't reopen agent scoring.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Agent scoring reopened.', 'success')
    emit('changed')
}
</script>

<template>
    <div class="card mb-3">
        <div class="card-body">
            <div class="d-flex align-items-center flex-wrap gap-2 mb-2">
                <h5 class="me-auto mb-0">Agents</h5>
                <button v-if="!closedAt" type="button" class="btn btn-sm btn-outline-danger" :disabled="!ended"
                        :title="ended ? '' : 'At the end time or later'" @click="close">Close agent scoring</button>
                <button v-else type="button" class="btn btn-sm btn-outline-secondary" @click="reopen">Reopen agent scoring</button>
            </div>
            <div v-if="ended && !closedAt" class="alert alert-warning py-2 small">
                The end time has passed and agent scoring is still open. Close it once the final marking is done.
            </div>

            <OneTimeSecret v-if="shownKey" :secret="shownKey" :label="`the key of ${shownKeyAgent}`"
                           @dismissed="shownKey = ''" />

            <DataTable v-if="agents.length">
                <thead>
                    <tr><th>Name</th><th>Last seen</th><th>Version</th><th>Default for</th><th>Key</th><th></th></tr>
                </thead>
                <tbody>
                    <tr v-for="agent in agents" :key="agent.id" :class="{ 'text-muted': !agent.enabled }">
                        <td>
                            {{ agent.name }}
                            <span v-if="agent.is_default" class="badge text-bg-primary">default</span>
                            <span v-if="agent.builtin" class="badge text-bg-info">built-in</span>
                            <span v-if="!agent.enabled" class="badge text-bg-secondary">disabled</span>
                            <div class="small text-muted">
                                {{ agent.round_interval_seconds }} s rounds, {{ agent.concurrency }} at a time<template v-if="agent.builtin">;
                                runs on the Arbitaja server</template><template v-else>;
                                addresses: {{ agent.allowed_addresses.join(', ') || 'any' }}</template>
                            </div>
                            <div v-if="unused(agent)" class="small text-warning-emphasis">
                                Not used: choose it as the default agent or for a check.
                            </div>
                        </td>
                        <td>{{ formatDateTime(agent.last_seen_at) }}</td>
                        <td>{{ agent.agent_version ?? '—' }}</td>
                        <td class="small">
                            <template v-if="agent.is_default">the competition<template v-if="agent.competitor_ids.length">, </template></template>
                            {{ agent.competitor_ids.map(competitorName).join(', ') }}
                            <template v-if="!agent.is_default && !agent.competitor_ids.length">—</template>
                        </td>
                        <td class="small">
                            <div v-for="key in agent.keys.filter(k => !k.revoked_at)" :key="key.id">
                                <code>{{ key.key_prefix }}…</code> until {{ formatDateTime(key.expires_at) }}
                            </div>
                        </td>
                        <td class="text-end text-nowrap">
                            <button type="button" class="btn btn-sm btn-outline-secondary me-1" @click="edit(agent)">Edit</button>
                            <button v-if="!agent.is_default" type="button" class="btn btn-sm btn-outline-secondary me-1"
                                    title="Runs the checks set to the competition's default agent" @click="makeDefault(agent)">Make default</button>
                            <button type="button" class="btn btn-sm btn-outline-secondary me-1"
                                    @click="toggleEnabled(agent)">{{ agent.enabled ? 'Disable' : 'Enable' }}</button>
                            <template v-if="!agent.builtin">
                                <button type="button" class="btn btn-sm btn-outline-secondary me-1" @click="renew(agent)">New key</button>
                                <button type="button" class="btn btn-sm btn-outline-secondary me-1" title="config.json for this agent"
                                        @click="showConfig(agent)"><i class="bi bi-file-earmark-code"></i> Configuration</button>
                                <button type="button" class="btn btn-sm btn-outline-danger" @click="remove(agent)">Delete</button>
                            </template>
                        </td>
                    </tr>
                </tbody>
            </DataTable>

            <div v-if="configText" class="card border-secondary mb-3">
                <div class="card-header d-flex align-items-center flex-wrap gap-2">
                    <span class="me-auto">config.json for <strong>{{ configAgent }}</strong></span>
                    <button type="button" class="btn btn-sm btn-outline-dark" @click="copy(configText, 'Configuration')">
                        <i class="bi bi-clipboard"></i> Copy</button>
                    <button type="button" class="btn btn-sm btn-outline-dark" @click="downloadConfig">
                        <i class="bi bi-download"></i> Download</button>
                    <button type="button" class="btn-close" aria-label="Close" @click="configText = ''"></button>
                </div>
                <div class="card-body">
                    <p class="small mb-2">
                        Fill in the SSH users and key files, put the agent's key in <code>/etc/arbitaja-agent/key</code>,
                        then run the agent with <code>-check</code>. The key is never part of this file.
                    </p>
                    <pre class="bg-body-tertiary border rounded p-2 mb-0 small" style="max-height: 24rem"><code>{{ configText }}</code></pre>
                </div>
            </div>

            <form class="border rounded p-3" @submit.prevent="save">
                <h6>{{ form.id ? `Edit ${agents.find(a => a.id === form.id)?.name ?? 'agent'}` : 'Register an agent' }}</h6>
                <div class="row g-2">
                    <div class="col-md-3">
                        <label class="form-label small mb-0" for="agent-name">Name</label>
                        <input id="agent-name" v-model="form.name" class="form-control form-control-sm" placeholder="lab" required
                               :disabled="editingBuiltin" />
                        <div class="form-text">{{ editingBuiltin ? "The built-in agent's name can't change." : "Lowercase letters, digits, - and _. Renaming keeps the agent's key." }}</div>
                    </div>
                    <div class="col-md-2">
                        <label class="form-label small mb-0" for="agent-interval">Round interval (s)</label>
                        <input id="agent-interval" v-model="form.interval" type="number" min="30" class="form-control form-control-sm" />
                        <div class="form-text">How often it runs every check. At least 30.</div>
                    </div>
                    <div class="col-md-2">
                        <label class="form-label small mb-0" for="agent-concurrency">At a time</label>
                        <input id="agent-concurrency" v-model="form.concurrency" type="number" min="1" max="64" class="form-control form-control-sm" />
                        <div class="form-text">Checks it runs at once, 1–64.</div>
                    </div>
                    <div v-if="!editingBuiltin" class="col-md-5">
                        <label class="form-label small mb-0" for="agent-addresses">Allowed addresses (optional)</label>
                        <input id="agent-addresses" v-model="form.addresses" class="form-control form-control-sm" placeholder="198.51.100.7/32" />
                        <div class="form-text">
                            Arbitaja accepts this agent's calls only from these addresses (CIDR ranges, separated by commas).
                            Enter the competition network's public address as Arbitaja sees it, or the web proxy's if the agent
                            uses one; not the agent host's private address. Empty: any address.
                        </div>
                    </div>
                    <div class="col-12">
                        <span class="form-label small mb-0 d-block">Default agent for these competitors</span>
                        <div class="form-text mt-0 mb-1">
                            It runs their checks set to "Competitor's default agent". Competitors without one use the
                            competition's default agent{{ defaultAgent ? ` (${defaultAgent.name})` : '' }}.
                        </div>
                        <div v-if="competitors.length" class="d-flex flex-wrap gap-3">
                            <div v-for="c in competitors" :key="c.competitor_id" class="form-check">
                                <input :id="'agent-competitor-' + c.competitor_id" v-model="form.competitorIds" :value="c.competitor_id"
                                       type="checkbox" class="form-check-input" />
                                <label :for="'agent-competitor-' + c.competitor_id" class="form-check-label small">
                                    {{ c.display_name ?? ('Competitor ' + c.competitor_id) }}
                                    <span v-if="otherAgentOf(c.competitor_id)" class="text-muted">(now {{ otherAgentOf(c.competitor_id)?.name }})</span>
                                </label>
                            </div>
                        </div>
                        <div v-else class="small text-muted">The competition has no competitors yet.</div>
                    </div>
                    <div class="col-12 d-flex align-items-center gap-3">
                        <div class="form-check">
                            <input id="agent-enabled" v-model="form.enabled" type="checkbox" class="form-check-input" />
                            <label for="agent-enabled" class="form-check-label small">Enabled</label>
                        </div>
                        <button type="submit" class="btn btn-sm btn-primary">{{ form.id ? 'Save agent' : 'Register agent' }}</button>
                        <button v-if="form.id" type="button" class="btn btn-sm btn-link" @click="form = emptyForm()">Cancel</button>
                    </div>
                </div>
            </form>
        </div>
    </div>
    <BuiltinAgentSetup v-if="builtinAgent" :competition-id="competitionId" :archived="!!competition.archived_at" />
</template>
