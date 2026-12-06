import { reactive, readonly } from 'vue'

const state = reactive({ message: '', type: 'primary', timeout: 3000, trigger: 0 })

/** The alert shown by `globalAlert.vue`, rendered once in App.vue. */
export const globalAlert = readonly(state)

export function showGlobalAlert(message: string, type = 'primary', timeout = 3000) {
    state.message = message
    state.type = type
    state.timeout = timeout
    state.trigger++
}
