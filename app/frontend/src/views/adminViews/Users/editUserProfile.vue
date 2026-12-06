<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import PulseLoader from 'vue-spinner/src/PulseLoader.vue';
import userProfile from '@/components/generic/userEdit/userProfile.vue';
import { apiClient, UserProfileResponse } from '@/services/api'

// Get the user we are editing
const route = useRoute();
const userID = Number(route.params.id)

const isLoading = ref(true)
const loadError = ref('')
const user = ref<UserProfileResponse>()

onMounted(async () => {
    const response = await apiClient.users.details(userID)
    if (response.success) {
        user.value = response.data
    } else {
        loadError.value = response.error.message
    }
    isLoading.value = false
})
</script>

<template>
    <div v-if="isLoading" class="position-absolute top-50 start-50">
        <PulseLoader />
    </div>
    <div v-else-if="!user" class="container p-3">
        <div class="alert alert-danger">Couldn't load user {{ userID }}: {{ loadError }}</div>
    </div>
    <userProfile v-else :user="user" />
</template>
