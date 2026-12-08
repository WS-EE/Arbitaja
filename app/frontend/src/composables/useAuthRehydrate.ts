import { ref } from 'vue'
import { useUserStore } from '@/stores/userStore'
import { fetchCurrentUserAuthorization } from '@/features/auth/actions'
import { apiClient } from '@/services/api'

interface LoadAuthOptions {
  force?: boolean
}


const loaded = ref(false)
const loading = ref(false)
const error = ref<string | null>(null)

let rehydratePromise: Promise<void> | null = null

async function loadAuth(options: LoadAuthOptions = {}) {
  const force = options.force ?? false
  const userStore = useUserStore()

  if (force) {
    loaded.value = false
    error.value = null
    rehydratePromise = null
  }

  if (loaded.value) {
    return
  }

  if (rehydratePromise) {
    return rehydratePromise
  }

  loading.value = true

  rehydratePromise = (async () => {
    try {
      const result =
          await fetchCurrentUserAuthorization()

        if (!result.success) {
            throw new Error(result.error.message ?? 'Failed to load authorization')
        }

      userStore.setUserAuthorization(result.data)
      // What CheckAccess allows (global, per competition, active roles); without it the
      // profile's keys are a rough fallback.
      const session = await apiClient.auth.session()
      if (session.success) userStore.applySession(session.data)
      error.value = null
    } catch (e) {
      userStore.clearUserAuthorization()

      error.value =
          e instanceof Error ? e.message : 'Unknown error'
    } finally {
      loaded.value = true
      loading.value = false
      rehydratePromise = null
    }
  })()

  return rehydratePromise
}

export async function ensureAuthRehydrated(
    options: LoadAuthOptions = {}
) {
  await loadAuth(options)

  return {
    loaded: loaded.value,
    error: error.value,
  }
}

export function useAuthRehydrate() {
  return {
    loaded,
    loading,
    error,
    loadAuth,
  }
}
