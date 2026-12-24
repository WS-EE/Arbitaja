<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
import DataTable from '@/components/generic/table/DataTable.vue'
import { computed, onMounted, ref } from 'vue'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import { matchRuleHelp, scriptHelp } from './scriptHelp'
import type {
    ApiResponse,
    CheckScriptResponse,
    CompetitorVariablesResponse,
    HistoryRefResponse,
    ScoringAgentResponse,
    ScoringCheckRequest,
    ScoringCheckResponse,
    TargetHostResponse,
} from '@/services/api'

/**
 * Setting up a competition's checks (specs 0023, 0030), on the competition admin page with MANAGE_SCORING_CHECKS
 * in the competition: target hosts, scripts (with help for the chosen interpreter), checks (each saying which
 * agent runs it) and competitor variables. Whoever edits these can run commands on the agent host
 * and on competitors' machines; every change is in the audit log, scripts with their SHA-256.
 */
const props = defineProps<{ competitionId: number }>()
const emit = defineEmits<{ (e: 'changed'): void }>()

const hosts = ref<TargetHostResponse[]>([])
const scripts = ref<CheckScriptResponse[]>([])
const checks = ref<ScoringCheckResponse[]>([])
const agents = ref<ScoringAgentResponse[]>([])
const agentsLoaded = ref(false)
const criteria = ref<HistoryRefResponse[]>([])
const variables = ref<CompetitorVariablesResponse[]>([])

const load = async () => {
    const id = props.competitionId
    const [h, s, c, a, f, v] = await Promise.all([
        apiClient.scoring.checks.hosts(id), apiClient.scoring.checks.scripts(id), apiClient.scoring.checks.list(id),
        apiClient.scoring.agents.list(id), apiClient.scoring.history.filters(id), apiClient.scoring.checks.variables(id),
    ])
    if (h.success) hosts.value = h.data
    if (s.success) scripts.value = s.data
    if (c.success) checks.value = c.data
    agentsLoaded.value = a.success
    agents.value = a.success ? a.data : []
    if (!a.success) showAlert("Couldn't load the agents.\n" + a.error.message, 'danger', 9000)
    // Linked criteria that aren't manual: a manual criterion can't have a check (the backend refuses it too).
    if (f.success) criteria.value = f.data.criteria.filter(criterion => criterion.active && !criterion.is_manual)
    if (v.success) {
        variables.value = v.data
        variableText.value = Object.fromEntries(v.data.map(row => [row.competitor_id, toText(row.variables)]))
    }
}
onMounted(load)

/** Shows the result; true when it worked. */
const done = async <T,>(response: ApiResponse<T>, failure: string, success: string): Promise<boolean> => {
    if (!response.success) {
        showAlert(`${failure}\n${response.error.message}`, 'danger', 9000)
        return false
    }
    showAlert(success, 'success')
    await load()
    emit('changed')
    return true
}

// Target hosts
const hostForm = ref({ id: 0, name: '', address: '', jump_address: '' })
const editHost = (host: TargetHostResponse) => {
    hostForm.value = { id: host.id, name: host.name, address: host.address, jump_address: host.jump_address ?? '' }
}
const saveHost = async () => {
    const { id, ...payload } = hostForm.value
    const response = id
        ? await apiClient.scoring.checks.updateHost(props.competitionId, id, payload)
        : await apiClient.scoring.checks.createHost(props.competitionId, payload)
    if (await done(response, "Couldn't save the target host.", 'Target host saved.')) {
        hostForm.value = { id: 0, name: '', address: '', jump_address: '' }
    }
}
const removeHost = async (host: TargetHostResponse) => {
    if (!(await confirm({ title: 'Delete the target host', message: `Delete the target host ${host.name}?`, confirmLabel: 'Delete', variant: 'danger' }))) return
    await done(await apiClient.scoring.checks.removeHost(props.competitionId, host.id), "Couldn't delete the target host.", 'Target host deleted.')
}

// Scripts
const interpreters = ['bash', 'sh', 'python3', 'powershell', 'cmd', 'pwsh']
const scriptForm = ref({ id: 0, name: '', interpreter: 'bash', body: '' })
const help = computed(() => scriptHelp[scriptForm.value.interpreter] ?? scriptHelp.bash)
const insertExample = () => { scriptForm.value.body = help.value.example }
const editScript = (script: CheckScriptResponse) => {
    scriptForm.value = { id: script.id, name: script.name, interpreter: script.interpreter, body: script.body }
}
const saveScript = async () => {
    const { id, ...payload } = scriptForm.value
    const response = id
        ? await apiClient.scoring.checks.updateScript(props.competitionId, id, payload)
        : await apiClient.scoring.checks.createScript(props.competitionId, payload)
    if (await done(response, "Couldn't save the script.", 'Script saved.')) {
        scriptForm.value = { id: 0, name: '', interpreter: 'bash', body: '' }
    }
}
const removeScript = async (script: CheckScriptResponse) => {
    if (!(await confirm({ title: 'Delete the script', message: `Delete the script ${script.name}?`, confirmLabel: 'Delete', variant: 'danger' }))) return
    await done(await apiClient.scoring.checks.removeScript(props.competitionId, script.id), "Couldn't delete the script.", 'Script deleted.')
}

// Checks
const matchRules = ['exit_code', 'exact', 'contains', 'wildcard', 'regex']
/** The agent select: 'competitor_default', 'competition_default' or 'agent:<id>' (spec 0030). */
type CheckForm = { id: number; criterion_id: number | ''; agent: string; script_id: number | ''; target_host_id: number | '';
    transport: string; match_rule: string; expected_output: string; timeout_seconds: number | ''; args: string }
const emptyCheck = (): CheckForm => ({ id: 0, criterion_id: '', agent: 'competitor_default', script_id: '', target_host_id: '',
    transport: 'ssh', match_rule: 'exit_code', expected_output: '', timeout_seconds: 30, args: '' })
const checkForm = ref<CheckForm>(emptyCheck())
const editCheck = (check: ScoringCheckResponse) => {
    checkForm.value = { id: check.id, criterion_id: check.criterion_id,
        agent: check.agent_mode === 'agent' ? `agent:${check.agent_id}` : check.agent_mode, script_id: check.script_id,
        target_host_id: check.target_host_id ?? '', transport: check.transport, match_rule: check.match_rule,
        expected_output: check.expected_output ?? '', timeout_seconds: check.timeout_seconds, args: check.args ?? '' }
}
const orUndefined = (value: number | '') => value === '' ? undefined : Number(value)
const agentLabel = (check: ScoringCheckResponse) => check.agent_mode === 'agent' ? nameOf(agents.value, check.agent_id)
    : check.agent_mode === 'competition_default' ? "competition's default" : "competitor's default"
// The built-in agent is never an implicit default (decision 0038).
const noDefault = computed(() => agentsLoaded.value && !agents.value.some(agent => agent.is_default))
const needsFallback = computed(() => !variables.value.length || variables.value.some(row => row.agent_id == null))
const agentWarning = (mode: string) => {
    if (!noDefault.value) return ''
    if (mode === 'competition_default') return 'No default agent. This check will not run.'
    if (mode === 'competitor_default' && needsFallback.value) {
        return 'No default agent. This check will not run for competitors without their own agent.'
    }
    return ''
}
const saveCheck = async () => {
    const form = checkForm.value
    const payload: ScoringCheckRequest = {
        criterion_id: orUndefined(form.criterion_id),
        agent_mode: form.agent.startsWith('agent:') ? 'agent' : form.agent,
        agent_id: form.agent.startsWith('agent:') ? Number(form.agent.slice(6)) : undefined,
        script_id: orUndefined(form.script_id), target_host_id: orUndefined(form.target_host_id),
        transport: form.transport, match_rule: form.match_rule,
        expected_output: form.match_rule === 'exit_code' ? undefined : form.expected_output,
        timeout_seconds: orUndefined(form.timeout_seconds), args: form.args || undefined,
    }
    const response = form.id
        ? await apiClient.scoring.checks.update(props.competitionId, form.id, payload)
        : await apiClient.scoring.checks.create(props.competitionId, payload)
    if (await done(response, "Couldn't save the check.", 'Check saved.')) checkForm.value = emptyCheck()
}
const removeCheck = async (check: ScoringCheckResponse) => {
    if (!(await confirm({ title: 'Delete the check', message: 'Delete this check with its runs?', confirmLabel: 'Delete', variant: 'danger' }))) return
    await done(await apiClient.scoring.checks.remove(props.competitionId, check.id), "Couldn't delete the check.", 'Check deleted.')
}
const nameOf = <T extends { id: number; name?: string }>(list: T[], id?: number) =>
    list.find(item => item.id === id)?.name ?? (id === undefined || id === null ? '' : `#${id}`)

// Competitor variables: "team=7 domain=team7.ws.ee"
const variableText = ref<Record<number, string>>({})
const toText = (values: Record<string, string>) => Object.entries(values).map(([k, v]) => `${k}=${v}`).join(' ')
const parse = (text: string): Record<string, string | number> => Object.fromEntries(text.split(/[\s,]+/)
    .filter(pair => pair.includes('='))
    .map(pair => {
        const [name, ...rest] = pair.split('=')
        const value = rest.join('=')
        return [name.trim(), /^-?\d+$/.test(value) ? Number(value) : value]
    }))
const saveVariables = async (row: CompetitorVariablesResponse) => {
    const response = await apiClient.scoring.checks.setVariables(props.competitionId, row.competitor_id,
        parse(variableText.value[row.competitor_id] ?? ''))
    await done(response, "Couldn't save the variables.", 'Variables saved.')
}
</script>

<template>
    <div class="card mb-3">
        <div class="card-body">
            <h5>Setup</h5>

            <h6 class="mt-3">Target hosts</h6>
            <DataTable v-if="hosts.length">
                <thead><tr><th>Name</th><th>Address</th><th>Jump host</th><th></th></tr></thead>
                <tbody>
                    <tr v-for="host in hosts" :key="host.id">
                        <td>{{ host.name }}</td>
                        <td><code>{{ host.address }}</code></td>
                        <td><code>{{ host.jump_address ?? '' }}</code></td>
                        <td class="text-end text-nowrap">
                            <button type="button" class="btn btn-sm btn-outline-secondary me-1" @click="editHost(host)">Edit</button>
                            <button type="button" class="btn btn-sm btn-outline-danger" @click="removeHost(host)">Delete</button>
                        </td>
                    </tr>
                </tbody>
            </DataTable>
            <form class="row g-2 align-items-end" @submit.prevent="saveHost">
                <div class="col-md-2"><input v-model="hostForm.name" class="form-control form-control-sm" placeholder="web" aria-label="Host name" /></div>
                <div class="col-md-4"><input v-model="hostForm.address" class="form-control form-control-sm" placeholder="10.0.{{team}}.10" aria-label="Address" /></div>
                <div class="col-md-4"><input v-model="hostForm.jump_address" class="form-control form-control-sm" placeholder="jump host (optional), jump-{{team}}.ws.ee" aria-label="Jump host" /></div>
                <div class="col-md-2"><button type="submit" class="btn btn-sm btn-primary w-100">{{ hostForm.id ? 'Save host' : 'Add host' }}</button></div>
            </form>

            <h6 class="mt-4">Scripts</h6>
            <DataTable v-if="scripts.length">
                <thead><tr><th>Name</th><th>Interpreter</th><th>SHA-256</th><th></th></tr></thead>
                <tbody>
                    <tr v-for="script in scripts" :key="script.id">
                        <td>{{ script.name }}</td>
                        <td>{{ script.interpreter }}</td>
                        <td><code class="small">{{ script.sha256.slice(0, 16) }}…</code></td>
                        <td class="text-end text-nowrap">
                            <button type="button" class="btn btn-sm btn-outline-secondary me-1" @click="editScript(script)">Edit</button>
                            <button type="button" class="btn btn-sm btn-outline-danger" @click="removeScript(script)">Delete</button>
                        </td>
                    </tr>
                </tbody>
            </DataTable>
            <form class="row g-2" @submit.prevent="saveScript">
                <div class="col-md-4"><input v-model="scriptForm.name" class="form-control form-control-sm" placeholder="Script name" aria-label="Script name" /></div>
                <div class="col-md-2">
                    <select v-model="scriptForm.interpreter" class="form-select form-select-sm" aria-label="Interpreter">
                        <option v-for="i in interpreters" :key="i" :value="i">{{ i }}</option>
                    </select>
                </div>
                <div class="col-12">
                    <textarea v-model="scriptForm.body" class="form-control form-control-sm font-monospace" rows="6"
                              :placeholder="help.example" aria-label="Script body"></textarea>
                </div>
                <div class="col-12 small">
                    <div class="text-muted mb-1">
                        In <code>{{ scriptForm.interpreter }}</code> the script reads what Arbitaja passes like this. Variable
                        names are uppercased (<code>team</code> → <code>ARB_VAR_TEAM</code>). <code v-pre>{{placeholders}}</code>
                        are filled in only in target host addresses and the expected output, never in the script.
                    </div>
                    <table class="table table-sm table-borderless w-auto mb-1">
                        <tbody>
                            <tr><td class="text-muted py-0">Target address</td><td class="py-0"><code>{{ help.target }}</code>
                                <span class="text-muted">(empty for a local check without a target host)</span></td></tr>
                            <tr><td class="text-muted py-0">Competitor id</td><td class="py-0"><code>{{ help.competitor }}</code></td></tr>
                            <tr><td class="text-muted py-0">Variable <code>team</code></td><td class="py-0"><code>{{ help.variable }}</code></td></tr>
                            <tr><td class="text-muted py-0">The check's arguments</td><td class="py-0"><code>{{ help.args }}</code></td></tr>
                        </tbody>
                    </table>
                    <div class="text-muted">
                        The check's match rule decides on the result: <code>exit_code</code> {{ matchRuleHelp.exit_code }};
                        the others compare the standard output. A timeout fails; a script that can't start is an error and changes nothing.
                        <button v-if="!scriptForm.body.trim()" type="button" class="btn btn-sm btn-link p-0 align-baseline"
                                @click="insertExample">Insert the example</button>
                    </div>
                </div>
                <div class="col-md-2"><button type="submit" class="btn btn-sm btn-primary w-100">{{ scriptForm.id ? 'Save script' : 'Add script' }}</button></div>
            </form>

            <h6 class="mt-4">Checks</h6>
            <DataTable v-if="checks.length">
                <thead><tr><th>Criterion</th><th>Script</th><th>Target</th><th>Rule</th><th>Agent</th><th></th></tr></thead>
                <tbody>
                    <tr v-for="check in checks" :key="check.id">
                        <td>{{ nameOf(criteria, check.criterion_id) }}</td>
                        <td>{{ nameOf(scripts, check.script_id) }}</td>
                        <td>{{ check.transport }}<template v-if="check.target_host_id"> → {{ nameOf(hosts, check.target_host_id) }}</template></td>
                        <td>{{ check.match_rule }} <code v-if="check.expected_output">{{ check.expected_output }}</code></td>
                        <td>
                            {{ agentLabel(check) }}
                            <div v-if="agentWarning(check.agent_mode)" class="small text-warning-emphasis">
                                {{ agentWarning(check.agent_mode) }}
                            </div>
                        </td>
                        <td class="text-end text-nowrap">
                            <button type="button" class="btn btn-sm btn-outline-secondary me-1" @click="editCheck(check)">Edit</button>
                            <button type="button" class="btn btn-sm btn-outline-danger" @click="removeCheck(check)">Delete</button>
                        </td>
                    </tr>
                </tbody>
            </DataTable>
            <form class="row g-2 align-items-start" @submit.prevent="saveCheck">
                <div class="col-md-3">
                    <label class="form-label small mb-0">Criterion (not manual)</label>
                    <select v-model="checkForm.criterion_id" class="form-select form-select-sm" :disabled="!!checkForm.id">
                        <option value="" disabled>Choose…</option>
                        <option v-for="c in criteria" :key="c.id" :value="c.id">{{ c.name }}</option>
                    </select>
                </div>
                <div class="col-md-3">
                    <label class="form-label small mb-0">Script</label>
                    <select v-model="checkForm.script_id" class="form-select form-select-sm">
                        <option value="" disabled>Choose…</option>
                        <option v-for="s in scripts" :key="s.id" :value="s.id">{{ s.name }}</option>
                    </select>
                </div>
                <div class="col-md-2">
                    <label class="form-label small mb-0">Target host{{ checkForm.transport === 'local' ? ' (optional)' : '' }}</label>
                    <select v-model="checkForm.target_host_id" class="form-select form-select-sm">
                        <option value="" :disabled="checkForm.transport === 'ssh'">{{ checkForm.transport === 'ssh' ? 'Choose…' : 'none' }}</option>
                        <option v-for="h in hosts" :key="h.id" :value="h.id">{{ h.name }}</option>
                    </select>
                </div>
                <div class="col-md-2">
                    <label class="form-label small mb-0">Transport</label>
                    <select v-model="checkForm.transport" class="form-select form-select-sm">
                        <option value="ssh">ssh (on the target)</option>
                        <option value="local">local (on the agent)</option>
                    </select>
                </div>
                <div class="col-md-2">
                    <label class="form-label small mb-0">Agent</label>
                    <select v-model="checkForm.agent" class="form-select form-select-sm"
                            title="Which agent runs this check for each competitor">
                        <option value="competitor_default">Competitor's default agent</option>
                        <option value="competition_default">Competition's default agent</option>
                        <option v-for="a in agents" :key="a.id" :value="'agent:' + a.id">This agent: {{ a.name }}</option>
                    </select>
                </div>
                <div class="col-md-2">
                    <label class="form-label small mb-0">Match rule</label>
                    <select v-model="checkForm.match_rule" class="form-select form-select-sm">
                        <option v-for="r in matchRules" :key="r" :value="r">{{ r }}</option>
                    </select>
                </div>
                <div class="col-md-4">
                    <label class="form-label small mb-0">Expected output</label>
                    <input v-model="checkForm.expected_output" class="form-control form-control-sm font-monospace"
                           :disabled="checkForm.match_rule === 'exit_code'" placeholder="team{{team}}.ws.ee" />
                    <div class="form-text">The check {{ matchRuleHelp[checkForm.match_rule] }}. Placeholders are filled in per competitor.</div>
                </div>
                <div class="col-md-2">
                    <label class="form-label small mb-0">Timeout (s)</label>
                    <input v-model="checkForm.timeout_seconds" type="number" min="1" max="300" class="form-control form-control-sm" />
                </div>
                <div class="col-md-2">
                    <label class="form-label small mb-0">Arguments</label>
                    <input v-model="checkForm.args" class="form-control form-control-sm" />
                </div>
                <div class="col-md-2">
                    <label class="form-label small mb-0">Add</label>
                    <button type="submit" class="btn btn-sm btn-primary w-100">{{ checkForm.id ? 'Save check' : 'Add check' }}</button>
                </div>
                <div v-if="agentWarning(checkForm.agent)" class="alert alert-warning small py-2" role="status">
                    {{ agentWarning(checkForm.agent) }}
                    Select an agent for this check. A user with access to the Agents tab can set a default there.
                </div>
            </form>

            <h6 class="mt-4">Competitor variables</h6>
            <p class="small text-muted mb-1">Pairs like <code>team=7 domain=team7.ws.ee</code>. Names: lowercase letters, digits and <code>_</code>.</p>
            <DataTable>
                <tbody>
                    <tr v-for="row in variables" :key="row.competitor_id">
                        <td class="w-25">{{ row.display_name ?? '#' + row.competitor_id }}</td>
                        <td>
                            <input v-model="variableText[row.competitor_id]" class="form-control form-control-sm font-monospace"
                                   :aria-label="`Variables of ${row.display_name}`" />
                            <div v-if="row.unfilled.length" class="small text-danger">Can't fill: {{ row.unfilled.join('; ') }}</div>
                        </td>
                        <td class="text-end"><button type="button" class="btn btn-sm btn-outline-primary" @click="saveVariables(row)">Save</button></td>
                    </tr>
                </tbody>
            </DataTable>
        </div>
    </div>
</template>
