import { ref } from 'vue'
import { useUserStore } from '@/stores/userStore'
import { fetchCurrentUserAuthorization } from '@/features/auth/actions'
import { apiClient } from '@/services/api'
import { showGlobalAlert } from '@/composables/useGlobalAlert'

interface LoadAuthOptions {
  force?: boolean
}


const loaded = ref(false)
const loading = ref(false)
const error = ref<string | null>(null)

let rehydratePromise: Promise<void> | null = null

// Tabs share the session cookie. Broadcast only an invalidation, never user data or permissions.
const roleChanges = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('arbitaja:roles')
export async function refreshAfterRoleChange() {
  roleChanges?.postMessage(null)
  // Another tab can change the session while our PUT response is in transit.
  // Use the same ordered session reads here and in the other tabs.
  await loadSession()
}

let sessionRequest = 0
async function loadSession() {
  const store = useUserStore()
  if (!store.isAuthenticated) return
  const request = ++sessionRequest
  const previous = store.activeRoleIds
  const session = await apiClient.auth.session()
  // A newer refresh or a logout supersedes this response.
  if (request !== sessionRequest || previous !== store.activeRoleIds) return
  if (session.success) {
    if (session.data.user_id !== store.id) {
      // Another tab logged into a different account. Reload its profile too.
      window.location.reload()
      return
    }
    store.applySession(session.data)
    error.value = null
  } else {
    // Never fall back to the profile's keys, which include inactive roles.
    store.clearSessionPermissions()
    error.value = session.error.message
    showGlobalAlert("Couldn't load your permissions, so most actions are hidden. Reload the page to try again.\n"
        + session.error.message, 'danger', 0)
  }
}
roleChanges?.addEventListener('message', async () => {
  // Don't supersede the first session load while a navigation guard is waiting for it.
  if (rehydratePromise) await rehydratePromise
  await loadSession()
})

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

      // The profile can include inactive roles. On refresh keep the last confirmed
      // session's keys until the new session arrives, and never carry them across users.
      if (userStore.id !== result.data.id) userStore.clearSessionPermissions()
      userStore.setUserAuthorization({ ...result.data, permissions: userStore.permissions })
      await loadSession()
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
  // On a direct link main.ts and the router both need the initial session.
  // A guard asking for a fresh login check can join the request already in flight.
  await (rehydratePromise ?? loadAuth(options))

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
