<script setup lang="ts">
/**
 * A secret the backend shows once (a personal API key, an agent key; spec 0033): the warning, a read-only
 * field that selects itself, Copy and "I have saved it". The secret lives only in the parent's ref, which
 * clears it on `dismissed`; never store it anywhere else.
 */
import { useCopyText } from '@/composables/useCopyText'

defineProps<{
    secret: string
    /** What the secret is, e.g. `the key "deploy"`. */
    label: string
}>()
const emit = defineEmits<{ dismissed: [] }>()
const copyText = useCopyText()
</script>

<template>
    <div class="alert alert-warning">
        <div class="fw-semibold">Copy {{ label }} now: it won't be shown again.</div>
        <div class="input-group mt-2">
            <input class="form-control font-monospace" :value="secret" readonly
                   @focus="($event.target as HTMLInputElement).select()" />
            <button type="button" class="btn btn-outline-dark" @click="copyText(secret, 'Key')">
                <i class="bi bi-clipboard"></i> Copy</button>
        </div>
        <button type="button" class="btn btn-sm btn-link px-0 mt-1" @click="emit('dismissed')">I have saved it</button>
    </div>
</template>
