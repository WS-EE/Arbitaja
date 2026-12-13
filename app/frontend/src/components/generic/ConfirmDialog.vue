<script setup lang="ts">
/**
 * The app's one confirmation dialog (spec 0033), rendered in App.vue and opened through `useConfirm()`.
 * A Bootstrap modal drawn by Vue (no Bootstrap JS): a title, the message as plain text, the confirm button
 * in the action's colour, and Cancel. Escape or a click outside cancels. Opened through `ask()`, it also has a
 * text field (Enter confirms), and with `mustEqual` the confirm button waits for the typed name.
 */
import { computed, nextTick, ref, watch } from 'vue'
import { answerConfirm, confirmState, setConfirmValue } from '@/composables/useConfirm'

const confirmButton = ref<HTMLButtonElement | null>(null)
const inputField = ref<HTMLInputElement | null>(null)
const canConfirm = computed(() => confirmState.mustEqual === null || confirmState.value === confirmState.mustEqual)
watch(() => confirmState.open, async (open) => {
    if (open) {
        await nextTick()
        ;(inputField.value ?? confirmButton.value)?.focus()
    }
})
</script>

<template>
    <template v-if="confirmState.open">
        <div class="modal d-block" tabindex="-1" role="dialog" aria-modal="true" aria-labelledby="confirmDialogTitle"
             @click.self="answerConfirm(false)" @keydown.esc="answerConfirm(false)">
            <div class="modal-dialog modal-dialog-centered">
                <div class="modal-content">
                    <div class="modal-header">
                        <h5 id="confirmDialogTitle" class="modal-title">{{ confirmState.title }}</h5>
                        <button type="button" class="btn-close" aria-label="Cancel" @click="answerConfirm(false)"></button>
                    </div>
                    <div class="modal-body">
                        <p class="mb-0" style="white-space: pre-line">{{ confirmState.message }}</p>
                        <div v-if="confirmState.inputLabel !== null" class="mt-3">
                            <label for="confirmDialogInput" class="form-label">{{ confirmState.inputLabel }}</label>
                            <input id="confirmDialogInput" ref="inputField" type="text" class="form-control" autocomplete="off"
                                   :value="confirmState.value" :maxlength="confirmState.maxLength ?? undefined"
                                   @input="setConfirmValue(($event.target as HTMLInputElement).value)"
                                   @keydown.enter.prevent="answerConfirm(true)">
                        </div>
                    </div>
                    <div class="modal-footer">
                        <button type="button" class="btn btn-outline-secondary" @click="answerConfirm(false)">Cancel</button>
                        <button ref="confirmButton" type="button" :class="'btn btn-' + confirmState.variant"
                                :disabled="!canConfirm" @click="answerConfirm(true)">{{ confirmState.confirmLabel }}</button>
                    </div>
                </div>
            </div>
        </div>
        <div class="modal-backdrop fade show"></div>
    </template>
</template>
