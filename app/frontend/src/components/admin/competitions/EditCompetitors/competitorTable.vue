<script setup lang="ts">
import DataTable from '@/components/generic/table/DataTable.vue'
import PaginationControls from '@/components/generic/PaginationControls.vue'
import { useClientPaging } from '@/composables/useClientPaging'
import { computed } from 'vue'

import { CompetitorResponse } from '@/services/api';

// Define props
const props = defineProps({
    competitors: {
        type: Array as () => Array<CompetitorResponse>,
        required: true
    },
    competition_id: {
        type: Number,
        default: 0
    },
    addActions: {
        type: Boolean,
        default: false
    }
})

// Paged in the browser (spec 0014): the competitors endpoint returns the whole list.
const paging = useClientPaging(computed(() => props.competitors))

// Define emits
const emit = defineEmits(['tableChanged'])

// Import components
import removeCompetitor from './removeCompetitor.vue';
import addEditCompetitor from './addEditCompetitor.vue';

// On event handler
const onRemoveCompetitor = () => {
    // When competitor remove tell table changed
    emit('tableChanged');
}
const onEditCompetitor = () => {
    // When competitor remove tell table changed
    emit('tableChanged');
}

</script>

<template>
    <DataTable class="mt-3">
        <thead>
            <tr>
                <th scope="col">ID</th>
                <th scope="col">Alias</th>
                <th scope="col">Full Name</th>
                <th scope="col" class="d-none d-lg-table-cell">E-Mail</th>
                <th scope="col" class="d-none d-md-table-cell">School</th>
                <th v-if="addActions" scope="col"></th>
            </tr>
        </thead>
        <tbody>
            <tr v-for="competitor in paging.pageItems.value" :key="competitor.id">
                <th scope="row">{{ competitor.id }}</th>
                <td>{{ competitor.alias }} <span v-if="competitor.user" class="badge text-bg-info ms-1" :title="'Linked to user ' + competitor.user.username">{{ competitor.user.username }}</span></td>
                <td>{{ competitor.personal_data?.full_name }}</td>
                <td class="d-none d-lg-table-cell">{{ competitor.personal_data?.email }}</td>
                <td class="d-none d-md-table-cell">{{ competitor.personal_data?.school?.name }}</td>
                <td v-if="addActions" class="text-end text-nowrap">
                    <addEditCompetitor
                        addButtonDivClass="btn btn-dark bi bi-pencil me-1"
                        buttonName=""
                        :modalId="'editCompetitor' + competitor.id"
                        :modalHeader="'Edit Competitor \'' + competitor.personal_data?.full_name + '\''"
                        :isEdit="true"
                        :competitor="competitor"
                        :competition_id="props.competition_id"
                        @editCompetitor="onEditCompetitor()"
                    />
                    <removeCompetitor 
                        addButtonDivClass="btn btn-danger bi bi-trash"
                        :modalId="'deleteCompetitor' + competitor.id"
                        :competition_id="props.competition_id"
                        :competitorId="competitor.id"
                        :competitorName="competitor.personal_data?.full_name"
                        @removeCompetitor="onRemoveCompetitor()"
                    />
                </td>
            </tr>
            <tr v-if="!competitors.length"><td :colspan="addActions ? 6 : 5" class="text-center text-muted">No competitors.</td></tr>
        </tbody>
    </DataTable>
    <PaginationControls :page="paging.page.value" :total-pages="paging.totalPages.value"
                        :total-elements="paging.totalElements.value" :page-size="paging.pageSize.value"
                        @go-to-page="paging.goToPage" @update:page-size="paging.pageSize.value = $event" />
</template>