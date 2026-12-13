<script setup lang="ts">
import { ask, confirm } from '@/composables/useConfirm'
import { formatDate } from '@/utils/format'
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { apiClient } from '@/services/api'
import type { CompetitionResponse } from '@/services/api'
import { useUserStore } from '@/stores/userStore'

/**
 * Archive, Unarchive and Delete for one competition (spec 0024), on the Details tab of the competition
 * admin page (spec 0030). Archive needs ARCHIVE_COMPETITIONS in the competition, an ended competition and
 * published scores; Unarchive the global UNARCHIVE_COMPETITIONS; Delete the global MANAGE_COMPETITIONS
 * (and DELETE_SCORING_RESULTS for a competition with scores, which the backend checks).
 */
const props = defineProps<{ competition: CompetitionResponse; afterDelete?: string }>()
const emit = defineEmits<{ (e: 'changed', competition: CompetitionResponse): void }>()

const userStore = useUserStore()
const router = useRouter()

const archived = computed(() => !!props.competition.archived_at)
const ended = computed(() => !!props.competition.end_time && new Date(props.competition.end_time).getTime() < Date.now())
const archiveBlocker = computed(() => {
    if (!ended.value) return "The competition hasn't ended yet"
    if (props.competition.publish_scores !== true) return 'Publish the scores before archiving'
    return ''
})
const canArchive = computed(() => !archived.value && userStore.hasPrivilege('ARCHIVE_COMPETITIONS', props.competition.id))
const canUnarchive = computed(() => archived.value && userStore.hasPrivilege('UNARCHIVE_COMPETITIONS'))
const canDelete = computed(() => userStore.hasPrivilege('MANAGE_COMPETITIONS'))

const archive = async () => {
    if (!(await confirm({ title: 'Archive the competition', message: `Archive '${props.competition.name}'? Its times, competitors, criteria links and scores become read-only.`, confirmLabel: 'Archive', variant: 'warning' }))) return
    const response = await apiClient.competitions.archive(props.competition.id)
    if (!response.success) {
        showAlert("Couldn't archive the competition.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Competition archived.', 'success')
    emit('changed', response.data)
}

const unarchive = async () => {
    const response = await apiClient.competitions.unarchive(props.competition.id)
    if (!response.success) {
        showAlert("Couldn't unarchive the competition.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert('Competition unarchived: it is published again and can change.', 'success')
    emit('changed', response.data)
}

const remove = async () => {
    const typed = await ask({
        title: 'Delete competition',
        message: archived.value
            ? `Delete '${props.competition.name}' with its scores? It is hidden at once and purged after the retention period; `
              + 'until then an admin can restore it.'
            : `Delete '${props.competition.name}'?`,
        inputLabel: "Type the competition's name to delete it",
        mustEqual: props.competition.name,
        confirmLabel: 'Delete',
        variant: 'danger',
    })
    if (typed === null) return
    const response = await apiClient.competitions.remove(props.competition.id)
    if (!response.success) {
        showAlert("Couldn't delete the competition.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert(response.data.message ?? 'Competition deleted.', 'success', 9000)
    await router.push(props.afterDelete ?? '/home')
}
</script>

<template>
    <div class="d-flex flex-wrap gap-2 align-items-center">
        <span v-if="archived" class="badge text-bg-secondary" :title="competition.archived_by ? `by ${competition.archived_by}` : ''">
            Archived {{ formatDate(competition.archived_at) }}
        </span>
        <span v-if="canArchive" :title="archiveBlocker">
            <button type="button" class="btn btn-sm btn-outline-secondary" :disabled="!!archiveBlocker" @click="archive">
                Archive
            </button>
        </span>
        <small v-if="canArchive && archiveBlocker" class="text-muted">{{ archiveBlocker }}</small>
        <button v-if="canUnarchive" type="button" class="btn btn-sm btn-outline-secondary" @click="unarchive">Unarchive</button>
        <button v-if="canDelete" type="button" class="btn btn-sm btn-outline-danger" @click="remove">Delete</button>
    </div>
</template>
