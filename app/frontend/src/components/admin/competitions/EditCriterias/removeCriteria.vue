<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { apiClient, ensureOk } from '@/services/api';

const props = defineProps({
    modalId: {
        type: String,
        default: "modelId"
    },
    addButtonDivClass: {
        type: String,
        default: 'btn btn-success',
    },
    criteriaId: {
        type: Number,
        required: true
    },
    criteriaName: {
        type: String,
    },
    competition_id: {
        type: Number,
        required: true
    },
})

const emit = defineEmits(['removeCriteria'])

const removeCriteria = async(criteriaId: number, criteriaName?: string) => {
    try {
        const response = await apiClient.scoring.criteria.removeFromCompetition(criteriaId, props.competition_id)
        ensureOk(response)
        emit('removeCriteria')
        showAlert('Criteria named ' + criteriaName + ' has been removed from competition.', 'success')
    } catch (error) {
        showAlert('Criteria ' + criteriaName + ' couldn\'t be removed.\n' + errorMessage(error), 'danger', 9000)
    }
}


// One dialog for every confirmation (spec 0033); modalId stays for callers that still pass it.
const confirmAndRemove = async () => {
    if (await confirm({ title: 'Remove the criterion', message: `Remove the criterion ${props.criteriaName} from this competition? Its scores stay and count again if you link it back.`, confirmLabel: 'Remove', variant: 'danger' })) {
        await removeCriteria(props.criteriaId, props.criteriaName)
    }
}
</script>

<template>
    <button type="button" :class="props.addButtonDivClass" :aria-label="'Remove from the competition'" @click="confirmAndRemove"></button>
</template>
