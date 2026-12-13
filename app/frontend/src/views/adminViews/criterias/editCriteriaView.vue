<script setup lang="ts">
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { errorMessage } from '@/utils/errors'
import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { apiClient, ScoringCriterionUpsertRequest } from '@/services/api';

const route = useRoute();
const router = useRouter();
const criteriaId = Number(route.params.id);

const form = ref<ScoringCriterionUpsertRequest>({
    name: '',
    description: '',
    total_points: 0,
    is_manual: false,
});

const isLoading = ref(true);

onMounted(async () => {
    try {
        const response = await apiClient.scoring.criteria.byId(criteriaId);
        if (!response.success) throw new Error(response.error.message || 'Unknown error');
        const found = response.data;
        form.value = {
            name: found.name ?? '',
            description: found.description ?? '',
            total_points: found.total_points ?? 0,
            is_manual: found.is_manual ?? false,
            // Not on this form, but sent back as they are: the update replaces every field.
            expected_result: found.expected_result,
            visibility_level: found.visibility_level,
        };
    } catch (e) {
        showAlert('Could not load criteria.\n' + errorMessage(e), 'danger', 9000);
    } finally {
        isLoading.value = false;
    }
});

const submit = async () => {
    try {
        const response = await apiClient.scoring.criteria.update(criteriaId, form.value);
        if (!response.success) throw new Error(response.error.message || 'Unknown error');
        showAlert('Criteria updated successfully.', 'success');
        setTimeout(() => router.push('/admin/criteria'), 1000);
    } catch (e) {
        showAlert('Could not update criteria.\n' + errorMessage(e), 'danger', 9000);
    }
};
</script>

<template>
    <div class="container mt-3">
        <h3>Edit Scoring Criteria</h3>
        <div v-if="isLoading" class="text-center p-4">Loading...</div>
        <form v-else @submit.prevent="submit" class="mt-3">
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">ID</label>
                <div class="col-sm-9">
                    <input :value="criteriaId" type="number" class="form-control" disabled />
                </div>
            </div>
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Name</label>
                <div class="col-sm-9">
                    <input v-model="form.name" type="text" class="form-control" required />
                </div>
            </div>
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Max Points</label>
                <div class="col-sm-9">
                    <input v-model="form.total_points" type="number" step="0.5" class="form-control" required />
                </div>
            </div>
            <div class="mb-3 row">
                <div class="col-sm-9 offset-sm-3">
                    <div class="form-check">
                        <input id="criterion-manual" v-model="form.is_manual" type="checkbox" class="form-check-input" />
                        <label for="criterion-manual" class="form-check-label">Manual</label>
                    </div>
                    <div class="form-text">Points are entered by people only; no automatic check can test it.</div>
                </div>
            </div>
            <div class="mb-3 row">
                <label class="col-sm-3 col-form-label">Description</label>
                <div class="col-sm-9">
                    <textarea v-model="form.description" class="form-control" rows="3"></textarea>
                </div>
            </div>
            <div class="d-flex justify-content-end gap-2 mb-4">
                <button type="button" class="btn btn-outline-dark" @click="router.back()">Cancel</button>
                <button type="submit" class="btn btn-success">Save</button>
            </div>
        </form>
    </div>
</template>
