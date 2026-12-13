<script setup lang="ts">
import { confirm } from '@/composables/useConfirm'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import {computed, onMounted, ref, watch} from 'vue';
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import {apiClient, CompetitorResponse, SchoolResponse, CompetitorUpsertRequest, UserProfileResponse,
    PossibleUserResponse, CompetitorUserLinkPreviewResponse, ensureOk } from '@/services/api';
import { useUserStore } from '@/stores/userStore';

const userStore = useUserStore()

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

// Spec 0034: a competitor links to a user explicitly. Linking an existing competitor shows what changes
// (the preview) and asks first; a linked competitor's name, email and school are the user's.
const isLinkedCompetitor = computed(() => props.isEdit && !!props.competitor.user)
const seesUsers = computed(() => userStore.hasPrivilege('VIEW_USERS'))

const describePreview = (preview: CompetitorUserLinkPreviewResponse) => {
    const labels: Record<string, string> = { full_name: 'Name', email: 'email', school: 'school' }
    if (!preview.differing_fields.length) {
        return `The competitor's data matches user '${preview.username}'. Link?`
    }
    const differing = preview.differing_fields.map(f => labels[f] ?? f).join(' and ')
    const own = [preview.competitor.full_name, preview.competitor.email, preview.competitor.school_name].filter(Boolean).join(', ')
    const users = [preview.user.full_name, preview.user.email, preview.user.school_name].filter(Boolean).join(', ')
    const kept = preview.kept_in_competitions.length
        ? `${preview.kept_in_competitions.map(n => `"${n}"`).join(', ')} will keep showing ${own}; everywhere else`
        : 'Everywhere'
    return `${differing.charAt(0).toUpperCase() + differing.slice(1)} differ. ${kept} the user's data (${users}) is used.\n\n`
        + 'The user then loses recording and unpublished results in competitions they compete in. Link?'
}

const linkToUser = async (userId: number) => {
    const preview = await apiClient.competitors.linkPreview(props.competitor.id, userId)
    if (!preview.success) {
        showAlert("Couldn't link the competitor.\n" + preview.error.message, 'danger', 9000)
        return
    }
    if (!(await confirm({ title: 'Link the competitor to a user', message: describePreview(preview.data), confirmLabel: 'Link', variant: 'primary' }))) return
    const linked = await apiClient.competitors.linkUser(props.competitor.id, userId)
    if (!linked.success) {
        showAlert("Couldn't link the competitor.\n" + linked.error.message, 'danger', 9000)
        return
    }
    showAlert(`Competitor ${linked.data.alias} is linked to ${linked.data.user?.username}.`, 'success')
    emit('editCompetitor')
}

const unlinkUser = async () => {
    if (!(await confirm({ title: 'Unlink the competitor', message: `Unlink competitor ${props.competitor.alias} from user '${props.competitor.user?.username}'? `
        + 'Every competition shows the competitor\'s own data again.', confirmLabel: 'Unlink', variant: 'danger' }))) return
    const response = await apiClient.competitors.unlinkUser(props.competitor.id)
    if (!response.success) {
        showAlert("Couldn't unlink the competitor.\n" + response.error.message, 'danger', 9000)
        return
    }
    showAlert(`Competitor ${response.data.alias} is unlinked.`, 'success')
    emit('editCompetitor')
}

// "Possible user": users with the same email or full name (needs VIEW_USERS), asked when a field changes.
const possibleUsers = ref<PossibleUserResponse[]>([])
const findPossibleUsers = async () => {
    if (!seesUsers.value || isLinkedCompetitor.value || competitorData.value.user_id) return
    const email = competitorData.value.email ?? ''
    const fullName = competitorData.value.full_name ?? ''
    if (!email.trim() && !fullName.trim()) {
        possibleUsers.value = []
        return
    }
    const response = await apiClient.competitors.possibleUsers(email, fullName)
    possibleUsers.value = response.success ? response.data : []
}
const linkPossibleUser = async (user: PossibleUserResponse) => {
    if (props.isEdit) {
        await linkToUser(user.id)
    } else {
        competitorData.value.user_id = user.id
        userName.value = user.username ?? ''
        possibleUsers.value = []
    }
}

// Edit a competitor: alias and display type, and an unlinked competitor's name and email.
const editCompetitor = async(id: number, editedCompetitor: CompetitorUpsertRequest) => {
    try {
        const response = await apiClient.competitors.update(id, editedCompetitor)
        ensureOk(response)

        showAlert('Edit competitor ' + competitorData.value.alias + ' was a success.', 'success')
        emit('editCompetitor')
    } catch (error) {
        showAlert("An error. Couldn't update competitor.\n" + errorMessage(error), 'danger')
    }
}

// Create a competitor, linked to a user when one is chosen (its data is then a copy of the user's).
const createAndAddCompetitor = async(competitor: CompetitorUpsertRequest) => {
    try {
        const response = await apiClient.competitors.create(competitor)
        ensureOk(response)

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
        ensureOk(response)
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
        ensureOk(response)
        allUsers.value = response.data.content
    } catch(error) {
        showAlert('Couldn\'t get data for all the users.\n' + errorMessage(error), 'danger', 9000)
    } finally {
        isLoadingUsers.value = false
    }
}

// The user picked in the dropdown: for a new competitor it is sent with the create request; an existing
// competitor is linked after the preview.
const changeLinkedUser = async (id: number, name?: string) => {
    if (id == null) {
        return
    }
    if (props.isEdit) {
        await linkToUser(id)
        return
    }
    competitorData.value.user_id = id
    userName.value = name ?? ''
}

// Set the new school
const changeSchool = (id: number, name?: string) => {
    competitorData.value.school_id = id
    selectedSchoolName.value = name ?? ''
}

// Edit mode changes alias, display type, and an unlinked competitor's name and email; the backend writes
// only the fields that changed. A linked competitor's name and email are the user's and shown read-only.
const syncFromCompetitor = () => {
    if (!props.isEdit) return
    competitorData.value.public_display_name_type = props.competitor.public_display_name_type ?? 1
    competitorData.value.alias = props.competitor.alias ?? ''
    competitorData.value.full_name = props.competitor.personal_data?.full_name ?? ''
    competitorData.value.email = props.competitor.personal_data?.email ?? ''
}
watch(() => props.competitor, syncFromCompetitor, { immediate: true })

// On mount load only the lists this modal shows: schools for a new unlinked competitor,
// users for a new linked one. Edit rows load users only when Link to a user is opened.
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

// Leave out users already linked to a competitor in this list.
const unLinkedUsers = computed(() => {
    const linkedUserIds = new Set(
        props.existingCompetitors
            .map(c => c.user?.id)
            .filter((id): id is number => id != null)
    )
    return allUsers.value.filter(user => !linkedUserIds.has(user.id))
})
const openUserPicker = async () => {
    if (!allUsers.value.length) await getAllUsers()
}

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
                                            @click="changeLinkedUser(user.id, user.username)"
                                            class="dropdown-item"
                                        >
                                            {{ user?.personal_data?.full_name }} ({{ user.username }})
                                        </li>
                                    </ul>
                                </div>
                            </div>
                        </div>
                    </div>
                    <!-- Edit: name and email (school stays; it needs the school list). Linked: the user's, read-only. -->
                    <div v-if="isEdit">
                        <div v-if="isLinkedCompetitor" class="row mt-2 mb-2">
                            <div class="col-4">
                                Linked user:
                            </div>
                            <div class="col">
                                <router-link v-if="seesUsers" :to="'/admin/users/user_edit/' + competitor.user?.id"
                                             class="badge text-bg-info text-decoration-none" data-bs-dismiss="modal">
                                    {{ competitor.user?.username }}
                                </router-link>
                                <span v-else class="badge text-bg-info">{{ competitor.user?.username }}</span>
                                <button type="button" class="btn btn-sm btn-outline-danger ms-2" @click="unlinkUser">Unlink</button>
                                <div class="form-text">Name and email are the user's: change them on the user's profile.</div>
                            </div>
                        </div>
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                Full Name:
                            </div>
                            <div class="col">
                                <input type="text" class="rounded p-1 form-control" v-model="competitorData.full_name"
                                       :readonly="isLinkedCompetitor" @change="findPossibleUsers">
                            </div>
                        </div>
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                E-Mail:
                            </div>
                            <div class="col">
                                <input type="text" class="rounded p-1 form-control" v-model="competitorData.email"
                                       :readonly="isLinkedCompetitor" @change="findPossibleUsers">
                            </div>
                        </div>
                        <div v-if="!isLinkedCompetitor && seesUsers" class="row mt-2 mb-2">
                            <div class="col-4">
                                Link to a user:
                            </div>
                            <div class="col">
                                <div class="btn-group">
                                    <button type="button" class="btn btn-outline-dark dropdown-toggle" data-bs-toggle="dropdown"
                                            aria-haspopup="true" aria-expanded="false" @click="openUserPicker">
                                        Select User
                                    </button>
                                    <ul class="dropdown-menu">
                                        <li class="px-2 py-1">
                                            <input type="search" class="form-control" placeholder="Search" aria-label="Search"
                                                   v-model="searchUsers" />
                                        </li>
                                        <li v-for="user in filteredUsers" :key="user.id" @click="changeLinkedUser(user.id, user.username)"
                                            class="dropdown-item">
                                            {{ user?.personal_data?.full_name }} ({{ user.username }})
                                        </li>
                                    </ul>
                                </div>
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
                                <input type="text" class="rounded p-1 form-control" v-model="competitorData.full_name"
                                       @change="findPossibleUsers">
                            </div>
                        </div>
                        <div class="row mt-2 mb-2">
                            <div class="col-4">
                                E-Mail:
                            </div>
                            <div class="col">
                                <input type="text" class="rounded p-1 form-control" v-model="competitorData.email"
                                       @change="findPossibleUsers">
                            </div>
                        </div>
                        <div v-if="competitorData.user_id" class="row mt-2 mb-2">
                            <div class="col-4">
                                Linked user:
                            </div>
                            <div class="col">
                                <span class="badge text-bg-info">{{ userName }}</span>
                                <button type="button" class="btn btn-sm btn-link" @click="competitorData.user_id = undefined">Don't link</button>
                                <div class="form-text">The competitor gets the user's name, email and school.</div>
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
                    <!-- Spec 0034: a user with the same email or full name may be this person. -->
                    <div v-if="possibleUsers.length && !competitorData.user_id && !isLinkedCompetitor" class="alert alert-info py-2 mb-0">
                        <div v-for="user in possibleUsers" :key="user.id">
                            Possible user: <strong>{{ user.username }}</strong> ({{ user.full_name }}, {{ user.email }})
                            <button type="button" class="btn btn-sm btn-outline-dark ms-2" @click="linkPossibleUser(user)">Link</button>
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