<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { globalAlert } from '@/composables/useGlobalAlert'

const visible = ref(false)
let hideTimer: ReturnType<typeof setTimeout> | null = null

// Immediate: an alert raised before the app mounted (main.ts loads the session first) shows once it does.
watch(
  () => globalAlert.trigger,
  (trigger) => {
    if (trigger === 0) return
    if (hideTimer) clearTimeout(hideTimer)
    visible.value = true
    if (globalAlert.timeout !== 0) {
      hideTimer = setTimeout(() => { visible.value = false }, globalAlert.timeout)
    }
  },
  { immediate: true }
)

onBeforeUnmount(() => {
  if (hideTimer) clearTimeout(hideTimer)
})
</script>

<template>
  <div class="container text-center fixed-bottom" style="pointer-events: none; z-index: 1090">
    <div class="row justify-content-center align-items-center align-self-center">
      <Transition class="m-2 col-10 col-md-8 col-lg-6" name="alert">
        <div
          v-if="visible"
          class="alert alert-sizes align-self-center"
          :class="'alert-' + globalAlert.type"
          role="alert"
          style="pointer-events: auto"
        >
          <!-- Plain text only: messages often contain user data (names, server errors). -->
          <span class="alert-text">{{ globalAlert.message }}</span>
          <button type="button" class="btn-close ms-2 align-middle" aria-label="Close" @click="visible = false"></button>
        </div>
      </Transition>
    </div>
  </div>
</template>

<style scoped>
.alert-text {
  white-space: pre-line;
}
</style>
