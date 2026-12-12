<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import {computed, onMounted, ref, watch} from 'vue';
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import {apiClient, CompetitorResponse, SchoolResponse, CompetitorUpsertRequest, UserProfileResponse} from '@/services/api';

const props = defineProps({
    competition_id: {
        type: Number,
        required: true
    },
    modalId: {
        type: String,
        default: "modelId"
    },
    buttonName: {
        type: String,
        default: 'Button',
    },
    addButtonDivClass: {
        type: String,
        default: '',
    },
    apiEndpoint: {
        type: String,
    },
    isLinked: {
        type: Boolean,
        default: false,
    },
    isEdit: {
        type: Boolean,
        default: false
    },
    existingCompetitors: {
        type: Array as () => Array<CompetitorResponse>,
        default: () => []
    },
    competitor: {
        type: Object as () => CompetitorResponse,
        default: () => ({})
    },
    modalHeader: {
        type: String,
        default: 'Edit Competitor'
    }
})

// personal data mappings
const competitorData = ref<CompetitorUpsertRequest>({
    alias: '',
    public_display_name_type: 1,
    personal_data_id: undefined,
    full_name: '',
    email: '',
    school_id: undefined,
    competition_id: props.competition_id,
})
const isLoadingMain = ref<boolean>(true)
const isLoadingSchool = ref<boolean>(true)
const isLoadingUsers = ref<boolean>(true)
const avaliableDisplayTypes = [
    { id: 1, name: "Full Name" },
    { id: 2, name: "School" },
    { id: 3, name: "Alias" }
]
const allSchools = ref<SchoolResponse[]>([])
const allUsers = ref<UserProfileResponse[]>([])

// Track selected school/user names for display in dropdowns
const selectedSchoolName = ref<string>('')
const userName = ref<string>('')

const emit = defineEmits(['addItem', 'editCompetitor'])

// Change public displayname type
const changeType = (id: number) => {
    competitorData.value.public_display_name_type = id
}

// Spec 0020: an email that belongs to a user is refused (409) unless the competitor is linked to
// that user. Ask, and send the request again with link_to_user.
const EMAIL_OF_A_USER = 'This email belongs to user'
const confirmLink = (message?: string) =>
    !!message?.startsWith(EMAIL_OF_A_USER)
    && window.confirm(message.split('.')[0] + '.\n\nLink this competitor to that user? '
        + 'They then lose recording and unpublished results in competitions they compete in.')

// Edit a competitor
const editCompetitor = async(id: number, editedCompetitor: CompetitorUpsertRequest) => {
    try {
        let response = await apiClient.competitors.update(id, editedCompetitor)
        if (!response.success && confirmLink(response.error.message)) {
            response = await apiClient.competitors.update(id, { ...editedCompetitor, link_to_user: true })
        }
        if (!response.success) {
            throw new Error(response.error.message || 'Unknown error');
        }

        showAlert('Edit competitor ' + competitorData.value.alias + ' was a success.', 'success')
        emit('editCompetitor')
    } catch (error) {
        showAlert("An error. Couldn't update competitor.\n" + errorMessage(error), 'danger')
    }
}

// Create either linked competitor or a "dummy" competitor
const createAndAddCompetitor = async(competitor: CompetitorUpsertRequest) => {
    try {
        let response = await apiClient.competitors.create(competitor)
        if (!response.success && confirmLink(response.error.message)) {
            response = await apiClient.competitors.create({ ...competitor, link_to_user: true })
        }

        if (!response.success) {
            throw new Error(response.error.message || 'Unknown error');
        }

        showAlert(props.buttonName + ' ' + competitorData.value.alias + ' was a success.', 'success')
        emit('addItem')
    } catch(e) {
        showAlert('Couldn\'t ' + props.buttonName + '.\n' + errorMessage(e), 'danger', 9000)
    }
}

// Get display type
const getDisplayTypeNameById = (id: number) => {
  const displayType = avaliableDisplayTypes.find(p => p.id == id)
  return displayType ? displayType.name : 'Not Set'
}

// Get schools for competition add
const getSchools = async() => {
    try {
        isLoadingSchool.value = true
        const response = await apiClient.schools.list({ size: 500 })
        if (!response.success) {
            throw new Error(response.error.message || 'Unknown error');
        }
        allSchools.value = response.data.content
    } catch(error) {
        showAlert('Couldn\'t get data for all the schools.\n' + errorMessage(error), 'danger', 9000)
    } finally {
        isLoadingSchool.value = false
    }
}

// Get all the users
const getAllUsers = async() => {
    try {
        isLoadingUsers.value = true
        const response = await apiClient.users.list({ size: 500 })
        if (!response.success) {
            throw new Error(response.error.message || 'Unknown error');
        }
        allUsers.value = response.data.content
    } catch(error) {
        showAlert('Couldn\'t get data for all the users.\n' + errorMessage(error), 'danger', 9000)
    } finally {
        isLoadingUsers.value = false
    }
}

// Do change the linked user displayed on the dropdown of the modal
const changeLinkedUser = (id: number, name?: string) => {
    if (id == null) {
        return
    }
    competitorData.value.personal_data_id = id
    userName.value = name ?? ''
}

// Set the new school
const changeSchool = (id: number, name?: string) => {
    competitorData.value.school_id = id
    selectedSchoolName.value = name ?? ''
}

// Edit mode changes alias, display type, name and email. Sending the existing personal_data_id
// keeps the same person; the backend writes only the fields that changed (spec 0020). A competitor
// who is also a user shares the user's name and email, so changing them needs MANAGE_USERS.
const syncFromCompetitor = () => {
    if (!props.isEdit) return
    competitorData.value.public_display_name_type = props.competitor.public_display_name_type ?? 1
    competitorData.value.alias = props.competitor.alias ?? ''
    competitorData.value.personal_data_id = props.competitor.personal_data?.id
    competitorData.value.full_name = props.competitor.personal_data?.full_name ?? ''
    competitorData.value.email = props.competitor.personal_data?.email ?? ''
}
watch(() => props.competitor, syncFromCompetitor, { immediate: true })

// On mount load only the lists this modal shows: schools for a new unlinked competitor,
// users for a new linked one. Edit rows need neither (the table has one modal per row).
onMounted(async() => {
    try {
        if (!props.isEdit && !props.isLinked) await getSchools();
        if (!props.isEdit && props.isLinked) await getAllUsers();
    } catch (error) {
        showAlert("Couldn't get competitor data.\n" + errorMessage(error), "danger")
    } finally {
        isLoadingSchool.value = false
        isLoadingUsers.value = false
        isLoadingMain.value = false
    }
})

// Search bar function
// filter schools based on name
const searchSchools = ref('');
const filteredSchools = computed(() => {
  const query = searchSchools.value.toLowerCase()
  return allSchools.value.filter(school =>
    school.name?.toLowerCase().includes(query)
  )
})

// filter out users that are already added
const unLinkedUsers = computed(() => {
    const existingUserIds = new Set(
        props.existingCompetitors
            .map(c => c.personal_data?.id)
            .filter((id): id is number => id != null)
    )
    return allUsers.value.filter(user => {
        const competitorDataId = user?.personal_data?.id
        return competitorDataId != null && !existingUserIds.has(competitorDataId)
    })
})

// filter users based on name
const searchUsers = ref('');
const filteredUsers = computed(() => {
  const query = searchUsers.value.toLowerCase()
  return unLinkedUsers.value.filter(user =>
    (user?.personal_data?.full_name ?? '').toLowerCase().includes(query)
  )
})

</script>

<template>
    <!-- Button trigger modal -->
    <button
        type="button"
        :class="addButtonDivClass"
        class="btn btn-success"
        data-bs-toggle="modal"
        :data-bs-target="'#' + modalId"
        
    >
        {{ props.buttonName }}
    </button>
    <!-- Modal -->
    <div 
        class="modal fade"
        :id="modalId"
        tabindex="-1"
        role="dialog"
        aria-labelledby="modalTitleId"
        aria-hidden="true"
    >
        <div class="modal-dialog" role="document">
            <div v-if="isLoadingMain" class="position-absolute top-50 start-50">
                <PulseLoader />
            </div>
            <div v-else class="modal-content">
                <div class="modal-header">
                    <h5 v-if="isEdit" class="modal-title" id="modalTitleId">
                        {{ props.modalHeader }}
                    </h5>
                    <h5 v-else class="modal-title" id="modalTitleId">
                        {{ props.buttonName }}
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
                    <div class="row mt-2 mb-2">
                        <div class="col-4">
                            Display Type:
                        </div>
                        <div class="col">
                        <!-- Default dropright button -->
                        <div class="btn-group">
                            <button type="button" class="btn btn-outline-dark dropdown-toggle" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false">
                                {{ getDisplayTypeNameById(competitorData.public_display_name_type) }}
                            </button>
                            
                            <ul class="dropdown-menu">
                                <li>
                                    
                                </li>
                                <!-- Dropdown menu links -->
                                <li 
                                    v-for="type in avaliableDisplayTypes" :key="type.id"
                                    @click="changeType(type.id)"
                                    class="dropdown-item"
                                >
                                    {{ type.name }}
                                </li>
                            </ul>
                        </div>
                    </div>
                    </div>
                    <div class="row mt-2 mb-2">
                        <div class="col-4">
                            Alias:
                        </div>
                        <div class="col">
                            <input type="text" class="rounded p-1 form-control" v-model="competitorData.alias">
                        </div>
                    </div>

                    <!-- Start linked user block -->
                    <div v-if="isLinked && !isEdit">
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                Linked User:
                            </div>
                            <div class="col">
                                <!-- Default dropright button -->
                                <div class="btn-group">
                                    <button type="button" class="btn btn-outline-dark dropdown-toggle" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false">
                                        {{ userName || 'Select User' }}
                                    </button>
                                    <ul class="dropdown-menu">
                                        <li class="px-2 py-1">
                                            <div class="input-group rounded">
                                                <input type="search" class="form-control rounded me-1 ms-1"
                                                    placeholder="Search" aria-label="Search" aria-describedby="search-addon"
                                                    v-model="searchUsers"
                                                />
                                            </div>
                                        </li>
                                        <!-- Dropdown menu links -->
                                        <li 
                                            v-for="user in filteredUsers" :key="user.id"
                                            @click="changeLinkedUser(user?.personal_data?.id!, user?.personal_data?.full_name)"
                                            class="dropdown-item"
                                        >
                                            {{ user?.personal_data?.full_name }}
                                        </li>
                                    </ul>
                                </div>
                            </div>
                        </div>
                    </div>
                    <!-- Edit: name and email (school stays; it needs the school list) -->
                    <div v-if="isEdit">
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                Full Name:
                            </div>
                            <div class="col">
                                <input type="text" class="rounded p-1 form-control" v-model="competitorData.full_name">
                            </div>
                        </div>
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                E-Mail:
                            </div>
                            <div class="col">
                                <input type="text" class="rounded p-1 form-control" v-model="competitorData.email">
                            </div>
                        </div>
                    </div>
                    <!-- Start unlinked user block -->
                    <div v-if="!isLinked && !isEdit">
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                Full Name:
                            </div>
                            <div class="col">
                                <input type="text" class="rounded p-1 form-control" v-model="competitorData.full_name">
                            </div>
                        </div>
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                E-Mail:
                            </div>
                            <div class="col">
                                <input type="text" class="rounded p-1 form-control" v-model="competitorData.email">
                            </div>
                        </div>
                        <!-- School logic -->
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                School:
                            </div>
                            <div class="col">
                                <!-- Default dropright button -->
                                <div class="btn-group">
                                    <button type="button" class="btn btn-outline-dark dropdown-toggle" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false">
                                        {{ selectedSchoolName || 'Select School' }}
                                    </button>
                                    <ul class="dropdown-menu">
                                        <li class="px-2 py-1">
                                            <div class="input-group rounded">
                                                <input type="search" class="form-control rounded me-1 ms-1"
                                                    placeholder="Search" aria-label="Search" aria-describedby="search-addon"
                                                    v-model="searchSchools"
                                                />
                                            </div>
                                        </li>
                                        <!-- Dropdown menu links -->
                                        <li 
                                            v-for="school in filteredSchools" :key="school.id"
                                            @click="changeSchool(school.id, school.name)" 
                                            class="dropdown-item"
                                        >
                                            {{ school.name }}
                                        </li>
                                    </ul>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>
                <div class="modal-footer">
                    <button
                        @click.prevent="createAndAddCompetitor(competitorData)"
                        type="button" 
                        class="btn btn-success" 
                        data-bs-dismiss="modal"
                        v-if="!isEdit"
                    >
                        Add
                    </button>
                    <button 
                        @click.prevent="editCompetitor(competitor.id, competitorData)"
                        type="button" 
                        class="btn btn-success" 
                        data-bs-dismiss="modal"
                        v-if="isEdit"
                    >
                        Edit
                    </button>
                    <button type="button" class="btn btn-outline-dark" data-bs-dismiss="modal">Close</button>
                </div>
            </div>
        </div>
    </div>

</template>