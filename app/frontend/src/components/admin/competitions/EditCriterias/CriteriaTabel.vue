<script setup lang="ts">
import DataTable from '@/components/generic/table/DataTable.vue'
import PaginationControls from '@/components/generic/PaginationControls.vue'
import { useClientPaging } from '@/composables/useClientPaging'
import { computed } from 'vue'

import { ScoringCriterionResponse } from '@/services/api';
// Import components
import addEditCriteria from '@/components/admin/competitions/EditCriterias/addEditCriteria.vue'
import removeCriteria from '@/components/admin/competitions/EditCriterias/removeCriteria.vue';


// Set props
const props = defineProps({ 
    criterias: {
        type: Array as () => Array<ScoringCriterionResponse>,
        required: true
    },
    competition_id: {
        type: Number,
        required: true
    },
    addActions: {
        type: Boolean,
        default: false
    }
})

// Paged in the browser (spec 0014): the criteria endpoint returns the whole list.
const paging = useClientPaging(computed(() => props.criterias))

// Define emits
const emit = defineEmits<{
    tableChanged: []
}>();

// Send event when changed removed
const onEditCriteria = () => {
    // emit that table changed
    emit('tableChanged');
}

// Send event when criteria removed
const onRemoveCriteria = () => {
    // emit that table changed
    emit('tableChanged');
}

</script>

<template>
    <!-- Table -->
    <DataTable class="mt-3">
        <thead>
            <tr>
                <th scope="col">ID</th>
                <th scope="col">Name</th>
                <th scope="col">Max Points</th>
                <th scope="col" class="d-none d-lg-table-cell">Description</th>
                <th scope="col" v-if="addActions"></th>
            </tr>
        </thead>
        <tbody>
            <tr v-for="criteria in paging.pageItems.value" :key="criteria.id">
                <th scope="row">{{ criteria.id }}</th>
                <td>{{ criteria.name }} <span v-if="criteria.is_manual" class="badge text-bg-secondary">manual</span></td>
                <td>{{ criteria.total_points }}</td>
                <td class="d-none d-lg-table-cell">{{ criteria.description }}</td>
                <td v-if="addActions" class="text-end text-nowrap">
                    <addEditCriteria
                        buttonName=""
                        :modalId="'editCriteria' + criteria.id"
                        :criteria="criteria"
                        :modalHeader="'Edit criteria ' + criteria.name"
                        :useButtonNameAsModalHeader="false"
                        :isAdd="false"
                        :competition_id="competition_id"
                        addButtonDivClass="btn btn-dark me-1 bi bi-pencil"
                        @addEditCriteria="onEditCriteria()"
                    />
                    <removeCriteria
                        addButtonDivClass="btn btn-danger bi bi-trash"
                        :modalId="'deleteCriteria' + criteria.id"
                        :criteriaId="criteria.id"
                        :criteriaName="criteria.name"
                        :competition_id="competition_id"
                        @removeCriteria="onRemoveCriteria()"
                    />
                </td>
            </tr>
            <tr v-if="!criterias.length"><td :colspan="addActions ? 5 : 4" class="text-center text-muted">No criteria.</td></tr>
        </tbody>
    </DataTable>
    <PaginationControls :page="paging.page.value" :total-pages="paging.totalPages.value"
                        :total-elements="paging.totalElements.value" :page-size="paging.pageSize.value"
                        @go-to-page="paging.goToPage" @update:page-size="paging.pageSize.value = $event" />
</template>