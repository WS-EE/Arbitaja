import './assets/css/main.css'

import 'bootstrap-icons/font/bootstrap-icons.css'
import 'bootstrap/dist/css/bootstrap.min.css'
import 'bootstrap'

import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { ensureAuthRehydrated } from '@/composables/useAuthRehydrate'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)
app.use(router)

ensureAuthRehydrated().finally(() => {
  app.mount('#app')
})