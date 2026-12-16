<script setup lang="ts">
import type { PermissionKey } from '@/utils/permissions'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import type { CompetitionResponse } from '@/services/api'
import { useUserStore } from '@/stores/userStore'
import addEditCompetition from '@/components/admin/competitions/addEditCompetition.vue'
import competitionLifecycleActions from '@/components/generic/competitions/competitionLifecycleActions.vue'
import editCompetitorsMain from '@/components/admin/competitions/EditCompetitors/editCompetitorsMain.vue'
import editCriteriasMain from '@/components/admin/competitions/EditCriterias/editCriteriasMain.vue'
import checksAgents from '@/components/generic/competitions/checks/checksAgents.vue'
import checksSetup from '@/components/generic/competitions/checks/checksSetup.vue'

/**
 * The competition admin page (spec 0030), opened with ACCESS_COMPETITION_ADMIN in that competition
 * (organisers and admins). Tabs: the competition's details (the edit form), competitors, criteria, agents and
 * the check setup, each shown only when its
 * calls will succeed. The open tab is in ?tab=, so links can open one. The run grid, Set points and Release
 * stay on the competition page for judges.
 */
type Tab = 'details' | 'competitors' | 'criteria' | 'agents' | 'setup'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const competitionId = computed(() => Number(route.params.id))
/** A key held in this competition (or globally). */
const can = (key: PermissionKey) => userStore.hasPrivilege(key, competitionId.value)
const competition = ref<CompetitionResponse | null>(null)
const closedAt = ref<string | undefined>()

// The competitor and criteria endpoints check their keys globally; linking competitors needs
// MANAGE_COMPETITIONS in this competition.
const tabs = computed(() => {
    const shown: { id: Tab; label: string }[] = []
    if (can('MANAGE_COMPETITIONS')) shown.push({ id: 'details', label: 'Details' })
    if (userStore.hasPrivilege('VIEW_COMPETITORS') && can('MANAGE_COMPETITIONS')) shown.push({ id: 'competitors', label: 'Competitors' })
    if (userStore.hasPrivilege('MANAGE_SCORING_CRITERIA')) shown.push({ id: 'criteria', label: 'Criteria' })
    if (can('MANAGE_SCORING_AGENTS')) shown.push({ id: 'agents', label: 'Agents' })
    if (can('MANAGE_SCORING_CHECKS')) shown.push({ id: 'setup', label: 'Checks setup' })
    return shown
})
const tab = computed<Tab | undefined>(() => {
    const asked = tabs.value.find(t => t.id === route.query.tab)
    return asked?.id ?? tabs.value[0]?.id
})
// Admins go back to Admin → Competitions → All competitions, organisers to their own list.
const listPath = computed(() => (userStore.hasPrivilege('ACCESS_ADMIN_PANEL') ? '/admin/competitions' : '/competition-admin'))
const open = (id: Tab) => router.replace({ query: { ...route.query, tab: id } })

const loadClosed = async () => {
    const runs = await apiClient.scoring.checks.runs(competitionId.value)
    if (runs.success) closedAt.value = runs.data.agent_scoring_closed_at ?? undefined
}

const load = async () => {
    const response = await apiClient.competitions.details(competitionId.value)
    if (!response.success) {
        showAlert("Couldn't load the competition.\n" + response.error.message, 'danger', 9000)
        return
    }
    competition.value = response.data
    if (can('VIEW_SCORING_CHECKS')) await loadClosed()
}
watch(competitionId, load, { immediate: true })
</script>

<template>
    <div class="container py-3">
        <div class="d-flex align-items-center flex-wrap gap-2 mb-3">
            <h3 class="me-auto mb-0">{{ competition?.name ?? 'Competition' }}</h3>
            <RouterLink class="btn btn-sm btn-outline-secondary" :to="listPath">All competitions</RouterLink>
            <RouterLink class="btn btn-sm btn-outline-dark" :to="`/competition/${competitionId}`">Open the competition page</RouterLink>
        </div>
        <template v-if="competition">
            <ul class="nav nav-tabs mb-3">
                <li v-for="t in tabs" :key="t.id" class="nav-item">
                    <button type="button" class="nav-link" :class="{ active: tab === t.id }" @click="open(t.id)">{{ t.label }}</button>
                </li>
            </ul>
            <template v-if="tab === 'details'">
                <!-- Re-created when archiving changes, so the form shows the new state. -->
                <addEditCompetition :key="'details' + competitionId + (competition.archived_at ?? '')" :is-edit="true" embedded @saved="load" />
                <!-- Archive, Unarchive and Delete (spec 0024), each button behind its own key. -->
                <div class="container border-top pt-3 pb-4">
                    <h5>Archive or delete</h5>
                    <competitionLifecycleActions :competition="competition" :after-delete="listPath"
                                                 @changed="changed => (competition = changed)" />
                </div>
            </template>
            <editCompetitorsMain v-if="tab === 'competitors'" :key="'competitors' + competitionId" embedded />
            <editCriteriasMain v-if="tab === 'criteria'" :key="'criteria' + competitionId" embedded />
            <checksAgents v-if="tab === 'agents'" :key="'agents' + competitionId"
                          :competition-id="competitionId" :competition="competition" :closed-at="closedAt" @changed="loadClosed" />
            <checksSetup v-if="tab === 'setup'" :key="'setup' + competitionId"
                         :competition-id="competitionId" />
            <p v-if="!tabs.length" class="text-muted">
                You can open this page, but you hold none of the keys its tabs need in this competition:
                MANAGE_COMPETITIONS (details; with VIEW_COMPETITORS also competitors), MANAGE_SCORING_CRITERIA (criteria),
                MANAGE_SCORING_AGENTS (agents) or MANAGE_SCORING_CHECKS (checks setup).
            </p>
        </template>
    </div>
</template>
