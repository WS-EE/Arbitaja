import './assets/css/main.css'

import 'bootstrap-icons/font/bootstrap-icons.css'
import 'bootstrap/dist/css/bootstrap.min.css'
import 'bootstrap'

import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { ensureAuthRehydrated } from '@/composables/useAuthRehydrate'
import { onUnauthorized } from '@/services/http'
import { useUserStore } from '@/stores/userStore'
import { showGlobalAlert } from '@/composables/useGlobalAlert'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)
app.use(router)

// A 401 while the app thinks someone is logged in: the server ended the session. Forget the user and go to the
// login page, back to this page afterwards. Visitors who aren't logged in get 401s on purpose and stay where they are.
onUnauthorized(() => {
  const store = useUserStore(pinia)
  if (!store.isAuthenticated) return
  store.clearUserAuthorization()
  // After the navigation: the failing call's own alert comes first and would replace this one.
  const tellUser = () => showGlobalAlert('Your session has ended. Log in again.', 'warning', 9000)
  const current = router.currentRoute.value
  if (current.path.startsWith('/login')) {
    tellUser()
  } else {
    router.push({ path: '/login', query: { redirect: current.fullPath } }).then(tellUser)
  }
})

ensureAuthRehydrated().finally(() => {
  app.mount('#app')
})