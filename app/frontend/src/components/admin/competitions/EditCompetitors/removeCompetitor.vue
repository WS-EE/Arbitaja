<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { apiClient, ensureOk } from '@/services/api'
const props = defineProps({
    modalId: {
        type: String,
        default: "modelId"
    },
    addButtonDivClass: {
        type: String,
        default: 'btn btn-success',
    },
    competition_id: {
        type: Number,
        required: true
    },
    competitorId: {
        type: Number,
        required: true
    },
    competitorName: {
        type: String,
    },
})

// Set event to emit
const emit = defineEmits(['removeCompetitor'])

const removeCompetitor = async(competitorId: number, competitorName?: string) => {
    try {
         // Delete competitor from competition
        const response = await apiClient.competitions.removeCompetitor(props.competition_id, competitorId)

        ensureOk(response)

        // emit event
        emit('removeCompetitor')

        // Show alert
        showAlert('Competitor named ' + competitorName + ' has been removed. ID: ' + competitorId, 'success')
    } catch (error) {
        // On error show error
        showAlert('Competitor name ' + competitorName + ' couldn\'t be removed.\n' + errorMessage(error), 'danger', 9000)
    }
}


// One dialog for every confirmation (spec 0033); modalId stays for callers that still pass it.
const confirmAndRemove = async () => {
    if (await confirm({ title: 'Remove the competitor', message: `Remove ${props.competitorName} (ID: ${props.competitorId}) from this competition? The competitor and any recorded scores stay.`, confirmLabel: 'Remove', variant: 'danger' })) {
        await removeCompetitor(props.competitorId, props.competitorName)
    }
}
</script>

<template>
    <button type="button" :class="props.addButtonDivClass" :aria-label="'Remove from the competition'" @click="confirmAndRemove"></button>
</template>
