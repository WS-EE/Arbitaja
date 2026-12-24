<script setup lang="ts">
import { RouterView, useRoute, useRouter } from 'vue-router'
import customFooter from '@/components/generic/customFooter.vue'
import globalAlert from '@/components/generic/globalAlert.vue'
import ConfirmDialog from '@/components/generic/ConfirmDialog.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { forbiddenLocation, missingPrivilege } from '@/router/access'
import { useUserStore } from '@/stores/userStore'
import { answerConfirm } from '@/composables/useConfirm'
import { apiClient } from '@/services/api'
import PulseSpinner from 'vue-spinner/src/PulseLoader.vue'

const backendLoading = ref(true)
const route = useRoute()
const router = useRouter()
const store = useUserStore()

// The confirmation dialog outlives the page that opened it.
watch(() => store.activeRoleIds, () => answerConfirm(false))

// A role switch doesn't trigger a navigation guard. Hide the old view immediately,
// even while the redirect is in progress.
const forbidden = computed(() => missingPrivilege(route))
watch(forbidden, denied => {
  if (!denied) return
  // Logout and an expired session already have their own redirects.
  if (store.isAuthenticated) void router.replace(forbiddenLocation)
}, { immediate: true })

onMounted(async () => {
  while (backendLoading.value) {
    const response = await apiClient.health()
    if (response.success) {
      backendLoading.value = false
    } else {
      await new Promise((resolve) => setTimeout(resolve, 2000))
    }
  }
})
</script>

<template>
  <div id="page-container" v-if="backendLoading" class="text-center justify-content-center align-items-center align-content-center">
    <h5 class="pb-3">Loading backend</h5>
    <PulseSpinner />
  </div>
  <div v-else id="page-container">
    <div id="content-wrap">
      <RouterView v-if="!forbidden" />
    </div>
    <customFooter />
  </div>
  <globalAlert />
  <ConfirmDialog />
</template>
