<script setup lang="ts">
import { ref } from 'vue'
import { confirm } from '@/composables/useConfirm'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'
import { formatDateTime } from '@/utils/format'
import type { BuiltinSecretInfoResponse, BuiltinSecretKind } from '@/services/api'

/**
 * One write-only secret of a built-in agent login (spec 0042): a private key (pasted or uploaded) or a password.
 * Shows only whether it is set, a key's fingerprint, when and by whom. The typed value lives in this component
 * until it is sent, and is cleared after a save whatever the result; it is never shown again.
 */
const props = defineProps<{
    info: BuiltinSecretInfoResponse
    kind: BuiltinSecretKind
    disabled?: boolean
    /** Sends the secret; resolves true when saved. */
    save: (value: string) => Promise<boolean>
    remove: () => Promise<boolean>
}>()

const editing = ref(false)
const value = ref('')
const busy = ref(false)
const label = props.kind === 'private_key' ? 'private key' : 'password'

const readFile = async (event: Event) => {
    const file = (event.target as HTMLInputElement).files?.[0]
    if (!file) return
    if (file.size > 16 * 1024) {
        showAlert('The file is larger than 16 KB: not a private key Arbitaja accepts.', 'danger', 9000)
        value.value = ''
        ;(event.target as HTMLInputElement).value = ''
        return
    }
    value.value = await file.text()
    ;(event.target as HTMLInputElement).value = ''
}

const submit = async () => {
    busy.value = true
    const secret = value.value
    value.value = ''
    const ok = await props.save(secret)
    busy.value = false
    if (ok) editing.value = false
}

const cancel = () => {
    value.value = ''
    editing.value = false
}

const removeSecret = async () => {
    if (!(await confirm({ title: `Remove the ${label}`, message: `Remove this ${label}? The agent stops using it at once.`, confirmLabel: 'Remove', variant: 'danger' }))) return
    busy.value = true
    await props.remove()
    busy.value = false
}
</script>

<template>
    <div class="small">
        <template v-if="!editing">
            <span v-if="info.set">
                <i class="bi bi-check-circle text-success"></i> set
                <code v-if="info.fingerprint" class="ms-1">{{ info.fingerprint }}</code>
                <span class="text-muted d-block">{{ formatDateTime(info.set_at) }}<template v-if="info.set_by">, {{ info.set_by }}</template></span>
            </span>
            <span v-else class="text-muted">not set</span>
            <div v-if="!disabled" class="mt-1">
                <button type="button" class="btn btn-sm btn-outline-secondary me-1" @click="editing = true">{{ info.set ? 'Replace' : 'Set' }}</button>
                <button v-if="info.set" type="button" class="btn btn-sm btn-outline-danger" :disabled="busy" @click="removeSecret">Remove</button>
            </div>
        </template>
        <form v-else autocomplete="off" @submit.prevent="submit">
            <template v-if="kind === 'private_key'">
                <textarea v-model="value" class="form-control form-control-sm font-monospace" rows="4" spellcheck="false"
                          placeholder="-----BEGIN OPENSSH PRIVATE KEY-----" required></textarea>
                <input type="file" class="form-control form-control-sm mt-1" aria-label="Upload a private key file" @change="readFile" />
                <div class="form-text">Unencrypted OpenSSH or PEM, at most 16 KB, without a passphrase. It is never shown again.</div>
            </template>
            <template v-else>
                <input v-model="value" type="password" class="form-control form-control-sm" autocomplete="new-password" required />
                <div class="form-text">Never shown again.</div>
            </template>
            <button type="submit" class="btn btn-sm btn-primary mt-1 me-1" :disabled="busy || !value">Save {{ label }}</button>
            <button type="button" class="btn btn-sm btn-link mt-1" @click="cancel">Cancel</button>
        </form>
    </div>
</template>
