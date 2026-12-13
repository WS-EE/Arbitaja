<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { confirm } from '@/composables/useConfirm'
import { formatDateTime } from '@/utils/format'
// Import modules
import { ref, onMounted, computed  } from 'vue';
import { useRoute, RouterLink } from 'vue-router';
import { DateTime } from "luxon";
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import { useRouter } from 'vue-router';
const router = useRouter();
import { apiClient, CompetitionResponse, CompetitionUpsertRequest, CompetitorResponse, ScoringCriterionResponse, UserProfileResponse, ensureOk } from '@/services/api';
import { useUserStore } from '@/stores/userStore';

import CriteriaTabel from './EditCriterias/CriteriaTabel.vue';
import competitorTable from './EditCompetitors/competitorTable.vue';

// Main content
const props = defineProps({
    isEdit: {
        type: Boolean,
        required: true,
    },
    // The Details tab of the competition admin page (spec 0030): no heading, no competitor and criteria
    // lists (they have their own tabs) and no Go Back.
    embedded: {
        type: Boolean,
        default: false,
    },
})
const emit = defineEmits<{ saved: [] }>()

// Set empty ref variables
const route = useRoute();
const isLoading = ref<boolean>(true);
const isLoadingCriteria = ref<boolean>(true)
const isLoadingcompetitors = ref<boolean>(true)
const competition = ref<CompetitionResponse>({} as CompetitionResponse);
const competitors = ref<CompetitorResponse[]>([]);
const start_time = ref<string | null>('');
const end_time = ref<string | null>('');
const score_showtime = ref<string | null>('');
// The saved times as the server sent them, to tell whether the form moved them (spec 0027).
const savedStart = ref<string | null>(null);
const savedEnd = ref<string | null>(null);
const criterias = ref<ScoringCriterionResponse[]>([]);
const adminUsers = ref<UserProfileResponse[]>([])

// organizer_id is only a display and contact field; rights come from an `organiser` role
// assignment in this competition, which the admin opts into here (spec 0005, phase 4).
const userStore = useUserStore()
const canAssignOrganiser = computed(() => userStore.hasPrivilege('ASSIGN_ROLES') && userStore.hasPrivilege('VIEW_ROLES'))
const organiserRoleId = ref<number | null>(null)
const makeOrganiser = ref(false)

const loadOrganiserRole = async () => {
    if (!canAssignOrganiser.value) return
    const response = await apiClient.roles.list({ search: 'organiser', size: 20 })
    if (response.success) {
        organiserRoleId.value = response.data.content.find(role => role.name === 'organiser')?.id ?? null
    }
}

// After a successful save: give the organizer the organiser role in this competition.
const assignOrganiserRole = async (competitionId: number, organizerId: number) => {
    if (!makeOrganiser.value || organiserRoleId.value === null) return
    const response = await apiClient.users.addRoleAssignment(organizerId, {
        role_id: organiserRoleId.value,
        competition_id: competitionId,
    })
    if (!response.success) {
        showAlert('The competition was saved, but the organiser role wasn\'t given.\n' + response.error.message, 'warning', 9000)
        return
    }
    makeOrganiser.value = false
}

// Get id of the competition
const competition_id: number = Number(route.params.id);

// function for getting criterias based on competition
const getCriteriasByCompetition = async(competitionId?: number) => {
    try {
        if(competitionId === undefined) {
            throw new Error('Competition ID is undefined');
        }

         // Get criterias based on competition id
         const response = await apiClient.scoring.criteria.byCompetition(competitionId)
         ensureOk(response)
         criterias.value = response.data

    } catch (error) {
        showAlert('Something went wrong while loading criterias.\n' + errorMessage(error), 'danger', 9000)
    } finally {
        isLoadingCriteria.value = false
    }
}

// function for getting the competition
const getCompetitionById = async(id?: number) => {
    try {
        // set loading to be true
        isLoading.value = true;
        // check the active link
        if (props.isEdit){
            if(id === undefined) {
                throw new Error('Competition ID is undefined');
            }

            // If prop schools is not defined try to get them ourselves
            const response = await apiClient.competitions.details(id);
            ensureOk(response)
            competition.value = response.data
            setOrganizer(competition.value.organizer)
            savedStart.value = competition.value.start_time ?? null
            savedEnd.value = competition.value.end_time ?? null

            const formatUtcToLocal = (isoString?: string | null) => {
                if (!isoString) {
                    return ''
                }
                return DateTime.fromISO(isoString, { zone: "utc" })
                    .setZone(DateTime.local().zoneName)
                    .toFormat("yyyy-MM-dd'T'HH:mm")
            }

            // Format dates
            start_time.value = formatUtcToLocal(competition.value.start_time)
            end_time.value = formatUtcToLocal(competition.value.end_time)
            score_showtime.value = formatUtcToLocal(competition.value.score_showtime)

            // Get competition criteria
            if (!props.embedded) {
                await getCriteriasByCompetition(competition_id);
                await getCompetitorsByCompetition(competition_id);
            }
        }

        if (!props.isEdit){
            // set empty values for displayed items
            competition.value = {} as CompetitionResponse;
        }

        // Get all users. Without VIEW_USERS (an organiser editing their competition) the organizer stays as it is.
        if (!userStore.hasPrivilege('VIEW_USERS')) return
        const response = await apiClient.users.list({ size: 500 })
        ensureOk(response)
        // Anyone can be named organizer: the field grants nothing. Replace the list (not push)
        // so that Discard, which reloads, does not duplicate it.
        adminUsers.value = response.data.content

    } catch(error) {
        // Throw error if fail
        showAlert('Something went wrong while loading competition.\n' + errorMessage(error), 'danger', 9000)
    } finally {
        // Show content when done loading
        isLoading.value = false
    }
}

// Get Competitors
const getCompetitorsByCompetition = async(competitionId?: number) => {
    try {
        // Set competitor loading to true when starting function
        isLoadingcompetitors.value = true

        if(competitionId === undefined) {
            throw new Error('Competition ID is undefined');
        }

         // Get competitors based on competition id
         const response = await apiClient.competitors.byCompetition(competitionId)
         ensureOk(response)
         competitors.value = response.data
    } catch(error) {
        // Throw console log error if fail
        showAlert('Something went wrong while loading competitors.\n' + errorMessage(error), 'danger', 9000)
    } finally {
        // Show content when done loading
        isLoadingcompetitors.value = false
    }
}

// actions on mount
// Publishing stops agent scoring (spec 0023): warn while it is open, i.e. the competition has checks and
// agent scoring isn't closed. Only checked for editors who may see the checks.
const agentScoringOpen = ref(false)
const loadAgentScoring = async () => {
    if (!props.isEdit || !userStore.hasPrivilege('VIEW_SCORING_CHECKS', competition_id)) return
    const [checks, status] = await Promise.all([
        apiClient.scoring.checks.list(competition_id), apiClient.scoring.checks.runs(competition_id),
    ])
    agentScoringOpen.value = checks.success && checks.data.length > 0 && status.success && !status.data.agent_scoring_closed_at
}

onMounted(async () => {
    await getCompetitionById(competition_id);
    await loadOrganiserRole();
    await loadAgentScoring();
})

// Change organizer
const setOrganizer = (user: CompetitionResponse['organizer']) => {
  competition.value.organizer = user
}

// discard change and reload the competition values again
const discardChanges = async() => {
    await getCompetitionById(competition_id);
}

const selectedOrganizerName = computed(() => {
  const match = adminUsers.value.find(u => u.id === competition.value?.organizer?.id)
  return match?.personal_data?.full_name ?? competition.value?.organizer?.full_name ?? 'Select organizer'
})

const sameTime = (a: string | null, b: string) =>
    a !== null && DateTime.fromISO(a, { zone: 'utc' }).toMillis() === DateTime.fromISO(b, { zone: 'utc' }).toMillis()

const scoresCount = (n: number) => n === 1 ? '1 score was' : `${n} scores were`

/**
 * Spec 0027: when the start or end time moved, asks the server how many recorded scores would fall outside the
 * new times, and has the admin confirm if any would. True when saving may go on.
 */
const confirmScoresOutside = async (id: number, start: string, end: string): Promise<boolean> => {
    if (sameTime(savedStart.value, start) && sameTime(savedEnd.value, end)) return true
    const response = await apiClient.competitions.scoresOutside(id, start, end)
    ensureOk(response)
    const outside = response.data
    if (outside.scores_before_start === 0 && outside.scores_after_end === 0) return true

    const counts: string[] = []
    const effects: string[] = []
    if (outside.scores_before_start > 0) {
        counts.push(`${scoresCount(outside.scores_before_start)} recorded before the new start (first at ${formatDateTime(outside.first_before_start)})`)
        effects.push('Scores before the start still count but aren\'t drawn on the chart.')
    }
    if (outside.scores_after_end > 0) {
        // "12 scores were recorded before the new start (…) and 91 after the new end (…)"
        const lead = counts.length ? `${outside.scores_after_end}` : `${scoresCount(outside.scores_after_end)} recorded`
        counts.push(`${lead} after the new end (last at ${formatDateTime(outside.last_after_end)})`)
        effects.push('Scores after the end stop counting.')
    }
    return confirm({
        title: 'Scores outside the new times',
        message: `${counts.join(' and ')}.\n${effects.join(' ')}\nSave anyway?`,
        confirmLabel: 'Save anyway',
        variant: 'warning',
    })
}

// Add/Save function
const saveComp = async() => {
    try {
        if (!start_time.value || !end_time.value || !score_showtime.value) {
            throw new Error('Start time, end time, and score show time are required');
        }

        const utcStart = DateTime.fromISO(start_time.value)
            .setZone(DateTime.local().zoneName)
            .toUTC()
            .toISO();
        const utcEnd = DateTime.fromISO(end_time.value)
            .setZone(DateTime.local().zoneName)
            .toUTC()
            .toISO();
        const utcScoreShow = DateTime.fromISO(score_showtime.value)
            .setZone(DateTime.local().zoneName)
            .toUTC()
            .toISO();

        if (!utcStart || !utcEnd || !utcScoreShow) {
            throw new Error('Invalid date values');
        }
        // The same rules and messages as the server (spec 0019). Same-format UTC ISO strings compare in time order.
        if (utcEnd <= utcStart) {
            throw new Error('The end time must be after the start time');
        }
        if (utcScoreShow < utcStart || utcScoreShow > utcEnd) {
            throw new Error('The score show time must be between the start and the end time');
        }

        competition.value.start_time = utcStart
        competition.value.end_time = utcEnd
        competition.value.score_showtime = utcScoreShow

        if(competition.value.organizer?.id === undefined) {
            throw new Error('Organizer is required');
        }
          const payload: CompetitionUpsertRequest = {
            name:           competition.value.name,
            start_time:     competition.value.start_time,
            end_time:       competition.value.end_time,
            score_showtime: competition.value.score_showtime,
            publish_scores: competition.value.publish_scores ?? false,
            organizer_id:   competition.value.organizer?.id,
          }

         // Try to edit or add competition
      if (props.isEdit) {
          if (!(await confirmScoresOutside(competition.value.id, utcStart, utcEnd))) return
          const response = await apiClient.competitions.update(competition.value.id, payload)
            ensureOk(response)
            savedStart.value = response.data.start_time ?? null
            savedEnd.value = response.data.end_time ?? null
            await assignOrganiserRole(competition.value.id, payload.organizer_id)
      } else {
          const response = await apiClient.competitions.create(payload)
          ensureOk(response)
          showAlert('Competition created', 'success')
          await assignOrganiserRole(response.data.id, payload.organizer_id)
          // Continue on the new competition's edit page, so saving again updates it
          // instead of creating a duplicate.
          await router.replace({ path: '/competition-admin/' + response.data.id, query: { tab: 'details' } })
          return
      }

        // Show success when everything is done
        showAlert('Successfully saved', 'success')
        emit('saved')
    } catch(error) {
        // Throw console log error if fail
        showAlert('Something went wrong while saving.\n' + errorMessage(error), 'danger')
    }
}

</script>

<template>
    <div v-if="isLoading" class="position-absolute top-50 start-50">
        <PulseLoader/>
    </div>
    <div v-else class="container p-3 container-bottom">
        <template v-if="!embedded">
            <h1 class="">Competition</h1>
            <p>
                ID: <strong>{{ competition.id }}</strong>
                |
                Name: <strong>{{ competition.name }}</strong></p>
            <p></p>
            <hr>
        </template>

        <!-- Personal data start block -->
        <h5>Main data</h5>
        <div class="row justify-content-start pt-3">
            <div class="col">
                <label for="fullName" class="form-label">Name</label>
            </div>
            <div class="col">
                <input
                    type="text"
                    class="form-control"
                    placeholder="Noor Meister"
                    name=""
                    id="fullName"
                    v-model="competition.name"
                />
            </div>
        </div>
        <div class="row justify-content-start pt-3">
            <div class="col">
                <label for="start_time" class="form-label">Start Time</label>
            </div>
            <div class="col">
                <input
                    type="datetime-local"
                    class="form-control"
                    v-model="start_time"
                    id="start_time"
                />
            </div>
        </div>
        <div class="row justify-content-start pt-3">
            <div class="col">
                <label for="end_time" class="form-label">End Time</label>
            </div>
            <div class="col">
                <input
                    type="datetime-local"
                    class="form-control"
                    v-model="end_time"
                    id="end_time"
                />
            </div>
        </div>
        <div class="row justify-content-start pt-3">
            <div class="col">
                <label for="score_showtime" class="form-label"
                    title="
                        Public accounts can only view score updates til this time. 
                        After that they turn stale and scores will stop updating for the public.
                        Scores will continue to update for admin users.
                    ">
                    Public Score Update Time
                    <i class="bi bi-info-circle"></i>
                </label>
                
                
            </div>
            <div class="col">
                <input
                    type="datetime-local"
                    class="form-control"
                    v-model="score_showtime"
                    id="score_showtime"
                />
            </div>
            
        </div>

        <div class="row justify-content-start pt-3">
            <div class="col">
                <label for="publish_scores" class="form-label"
                    title="When on, logged-in users can see the per-criterion results. Admins always can.">
                    Publish Scores
                    <i class="bi bi-info-circle"></i>
                </label>
            </div>
            <div class="col">
                <div class="form-check form-switch">
                    <input
                        class="form-check-input"
                        type="checkbox"
                        role="switch"
                        id="publish_scores"
                        v-model="competition.publish_scores"
                    />
                </div>
            </div>
        </div>
        <div v-if="agentScoringOpen" class="alert alert-warning mt-2 mb-0 py-2 small">
            Agent scoring is open. While the scores are published, agents' results are kept as runs but record no
            scores; turning Publish Scores off again resumes agent scoring. Close agent scoring on the Agents tab first
            if no more results should come in.
        </div>

        <!-- Organizer data start block -->
        <h5 class="pt-3">Organizer</h5>
        <div class="row pt-3">
            <div class="col">
                <label for="">Name</label>
            </div>
            <div class="col">
                
                <div class="btn-group">
                    <button type="button" class="btn btn-outline-dark dropdown-toggle" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false">
                      {{ selectedOrganizerName }}
                    </button>
                    <ul class="dropdown-menu">
                        <li v-for="user in adminUsers" :key="user.id">
                            <button type="button" class="dropdown-item" @click="setOrganizer(user)">
                                {{ user.personal_data?.full_name ?? user.username }}
                            </button>
                        </li>
                    </ul>
                </div>
                <div v-if="canAssignOrganiser && organiserRoleId !== null" class="form-check mt-2">
                    <input class="form-check-input" type="checkbox" id="makeOrganiser" v-model="makeOrganiser" />
                    <label class="form-check-label" for="makeOrganiser">Make this person the organiser</label>
                    <div class="form-text">
                        Gives them the <code>organiser</code> role in this competition when you save: they can then edit it
                        and its competitors, see unpublished results and record points. The name alone grants nothing.
                    </div>
                </div>
            </div>
        </div>
        <!-- Competitors -->
        <div class="row pt-3" v-if="isEdit && !embedded">
            <div class="col">
                <h5 class="">Competitors</h5>
            </div>
            <div class="col">
                <!-- Horizontal under breakpoint -->
                <RouterLink :to="{ path: '/competition-admin/' + competition.id, query: { tab: 'competitors' } }" class="btn btn-outline-dark">Edit Competitors</RouterLink>
            </div>
            <competitorTable :competitors="competitors" :addActions="false"/>
        </div>
        <!-- Criterias -->
        
        <div class="row pt-3" v-if="isEdit && !embedded">
            <div class="col justify-content-center">
                <h5 >Criteria</h5>
            </div>
            <div class="col">
                <!-- Horizontal under breakpoint -->
                <ul class="list-group list-group-horizontal">
                    <RouterLink :to="{ path: '/competition-admin/' + competition.id, query: { tab: 'criteria' } }" class="btn btn-outline-dark">Edit Criteria</RouterLink>
                </ul>       
            </div>
            <CriteriaTabel :criterias="criterias" :competition_id="competition.id"/>
        </div>

    </div>
    <!-- Action Buttons -->
    <div class="container d-flex justify-content-end align-items-end pt-3 pb-4 mb-3">
        <button @click.prevent="saveComp()" class="btn btn-success me-3">Save<i class="ms-1 bi bi-floppy"></i></button>
        <button @click="discardChanges()" class="btn btn-outline-danger me-3">Discard<i class="ms-1 bi bi-trash"></i></button>
        <button v-if="!embedded" @click="router.back()" class="btn btn-outline-dark me-3">Go Back</button>
    </div>
</template>