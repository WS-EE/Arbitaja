import { useClipboard } from '@vueuse/core'
import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'

/**
 * Copies text to the clipboard and says whether it worked (spec 0033). Call in setup; `what` names the
 * thing in the alert ("Key", "Configuration").
 */
export const useCopyText = () => {
    const { copy, isSupported } = useClipboard({ legacy: true })
    return async (text: string, what: string) => {
        try {
            if (!isSupported.value) throw new Error('no clipboard')
            await copy(text)
            showAlert(`${what} copied.`, 'success')
        } catch {
            showAlert(`Copying failed; select the ${what.toLowerCase()} and copy it by hand.`, 'warning', 6000)
        }
    }
}
