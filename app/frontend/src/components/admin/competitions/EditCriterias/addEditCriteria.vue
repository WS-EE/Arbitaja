<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { ref, onMounted } from 'vue';
import { apiClient, ScoringCriterionUpsertRequest, ensureOk } from '@/services/api';

const props = defineProps({
    modalId: {
        type: String,
        default: "modelId"
    },
    buttonName: {
        type: String,
        default: 'Button',
    },
    useButtonNameAsModalHeader: {
        type: Boolean,
        default: true
    },
    modalHeader: {
        type: String,
    },
    addButtonDivClass: {
        type: String,
        default: 'btn btn-success',
    },
    isAdd: {
        type: Boolean,
        required: true
    },
    competition_id: {
        type: Number,
        default: 0,
    },
    criteria: {
        type: Object,
        // A factory: a plain object default would be one object shared by every Add form.
        default: () => ({
            name: '',
            description: '',
            total_points: '',
            is_manual: false,
        })
    }
})
// The form edits a copy, filled again each time the modal opens: closing it without saving leaves the list as it
// was. The copy keeps the fields this form doesn't show (expected_result, visibility_level), which the update
// replaces.
const modalCriteria = ref();
const resetForm = () => {
    modalCriteria.value = { ...props.criteria }
}

const isLoading = ref(true)

// Set emits
const emit = defineEmits(['addEditCriteria'])

// Create either linked competitor or a "dummy" competitor
const addEditCriteria = async(addEditCriteria: ScoringCriterionUpsertRequest, competition_id: number, scoringCriteriaId?: number) => {
    try {
        // Set competition_id for the object
        modalCriteria.value.competition_id = competition_id
        
        // Make the api call
        if (props.isAdd) {
        
            // add the new criteria
            const response = await apiClient.scoring.criteria.create(addEditCriteria)
            ensureOk(response)

            // show alert of success
            await showAlert(props.buttonName + ' ' + addEditCriteria.name + ' was a success.', 'success')

            // Add empty value to fields
            modalCriteria.value.id = ''
            modalCriteria.value.name = ''
            modalCriteria.value.total_points = ''
            modalCriteria.value.description = ''
            modalCriteria.value.is_manual = false

        } else {
            if(!scoringCriteriaId) {
                throw new Error('No scoring criteria id provided for editing')
            }
             // Register the item with personal data
             const response = await apiClient.scoring.criteria.update(scoringCriteriaId, addEditCriteria)
             ensureOk(response)

            // Edit alert success
            await showAlert('Editing criteria ' + addEditCriteria.name + ' was a success.', 'success')
        }

        // Notify table changed
        emit('addEditCriteria');
        
    } catch(e) {
        showAlert('Couldn\'t ' + props.buttonName + '.\n' + errorMessage(e), 'danger', 9000)
    }
}

onMounted(() => {
    resetForm()
    isLoading.value = false
})

</script>

<template>
    <!-- Button trigger modal -->
    <button
        v-if="!isLoading"
        type="button"
        :class="addButtonDivClass"
        data-bs-toggle="modal"
        :data-bs-target="'#' + modalId"
        @click="resetForm"
    >
        {{ props.buttonName }}
    </button>
    <!-- Modal -->
    <div
        v-if="!isLoading"
        class="modal fade"
        :id="modalId"
        tabindex="-1"
        role="dialog"
        aria-labelledby="modalTitleId"
        aria-hidden="true"
    >
        <div class="modal-dialog" role="document">
            <div class="modal-content">
                <div class="modal-header">
                    <h5 v-if="props.useButtonNameAsModalHeader" class="modal-title" id="modalTitleId">
                        {{ props.buttonName }}
                    </h5>
                    <h5 v-else class="modal-title" id="modalTitleId">
                        {{ props.modalHeader }}
                    </h5>
                    <button
                        type="button"
                        class="btn-close"
                        data-bs-dismiss="modal"
                        aria-label="Close"
                    ></button>
                </div>
                <div class="modal-body">
                <!-- Normal block -->
                    <div v-if="!isAdd" class="row mt-2 mb-2">
                        <div class="col-4">
                            <label for="criteriaId" class="form-label">ID</label>
                        </div>
                        <div class="col">
                            <input id="criteriaId" type="number" class="rounded p-1 form-control" v-model="modalCriteria.id" disabled>
                        </div>
                    </div>
                    <div class="row mt-2 mb-2">
                        <div class="col-4">
                            <label for="fullName" class="form-label">Name</label>
                        </div>
                        <div class="col">
                            <input 
                                type="text"
                                placeholder="Criteria name"
                                id="criteriaName"
                                class="rounded p-1 form-control" v-model="modalCriteria.name">
                        </div>
                    </div>
                    <div class="row mt-2 mb-2">
                        <div class="col-4">
                            <label for="fullName" class="form-label">Max Points</label>
                        </div>
                        <div class="col">
                            <input 
                                type="number"
                                placeholder="1.5"
                                id="criteriaName"
                                class="rounded p-1 form-control" v-model="modalCriteria.total_points">
                        </div>
                    </div>
                    <div class="row mt-2 mb-2">
                        <div class="col-4">
                            <label for="fullName" class="form-label">Description</label>
                        </div>
                        <div class="col">
                            <textarea
                                placeholder="This is an awesome criteria"
                                id="criteriaName"
                                class="rounded p-1 form-control"
                                v-model="modalCriteria.description"></textarea>
                        </div>
                    </div>
                    <div class="row mt-2 mb-2">
                        <div class="col offset-4">
                            <div class="form-check">
                                <input :id="'criterionManual' + (modalCriteria.id ?? 'new')" v-model="modalCriteria.is_manual"
                                       type="checkbox" class="form-check-input">
                                <label :for="'criterionManual' + (modalCriteria.id ?? 'new')" class="form-check-label">Manual</label>
                            </div>
                            <div class="form-text">Points are entered by people only; no automatic check can test it.</div>
                        </div>
                    </div>
                </div>
                <div class="modal-footer">
                    <button v-if="isAdd" @click.prevent="addEditCriteria(modalCriteria, props.competition_id)" type="button" class="btn btn-success" data-bs-dismiss="modal">Add</button>
                    <button v-else @click.prevent="addEditCriteria(modalCriteria, props.competition_id, modalCriteria.id)" type="button" class="btn btn-success" data-bs-dismiss="modal">Edit</button>
                    <button type="button" class="btn btn-outline-dark" data-bs-dismiss="modal">Close</button>
                </div>
            </div>
        </div>
    </div>
</template>

