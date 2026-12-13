import { reactive, readonly } from 'vue'

export type ConfirmOptions = {
    title: string
    /** Plain text; `\n` breaks lines. Never HTML: it often holds names (decisions/0006). */
    message: string
    /** The confirm button's text, e.g. "Delete". */
    confirmLabel?: string
    /** The confirm button's colour: `danger` for deletes and anything that can't be undone. */
    variant?: 'danger' | 'primary' | 'warning'
}

export type AskOptions = ConfirmOptions & {
    /** The text field's label, e.g. "Reason (optional)". */
    inputLabel: string
    /** When set, the confirm button stays disabled until the field holds exactly this (a typed name). */
    mustEqual?: string
    maxLength?: number
}

const state = reactive({
    open: false,
    title: '',
    message: '',
    confirmLabel: 'OK',
    variant: 'primary' as NonNullable<ConfirmOptions['variant']>,
    /** null: no text field. */
    inputLabel: null as string | null,
    mustEqual: null as string | null,
    maxLength: null as number | null,
    value: '',
})
let pending: ((answer: string | null) => void) | null = null

/** The dialog `ConfirmDialog.vue` shows, rendered once in App.vue (spec 0033). Only `setConfirmValue` writes the field. */
export const confirmState = readonly(state)

export function setConfirmValue(value: string) {
    state.value = value
}

/** Closes the dialog: `true` confirms (with the field's text), `false` cancels. */
export function answerConfirm(answer: boolean) {
    if (answer && state.mustEqual !== null && state.value !== state.mustEqual) return
    state.open = false
    const resolve = pending
    pending = null
    resolve?.(answer ? state.value : null)
}

function open(options: ConfirmOptions, input?: Omit<AskOptions, keyof ConfirmOptions>): Promise<string | null> {
    if (pending) answerConfirm(false)
    state.title = options.title
    state.message = options.message
    state.confirmLabel = options.confirmLabel ?? 'OK'
    state.variant = options.variant ?? 'primary'
    state.inputLabel = input?.inputLabel ?? null
    state.mustEqual = input?.mustEqual ?? null
    state.maxLength = input?.maxLength ?? null
    state.value = ''
    state.open = true
    return new Promise(resolve => { pending = resolve })
}

/**
 * Asks in the app's one confirm dialog: `if (!(await confirm({ title, message, ... }))) return`.
 * A dialog still open is answered "no" first.
 */
export async function confirm(options: ConfirmOptions): Promise<boolean> {
    return (await open(options)) !== null
}

/**
 * The same dialog with a text field (a reason, a typed name): the text on confirm, `null` on cancel.
 * An empty field confirms with `''`, unless `mustEqual` is set.
 */
export function ask(options: AskOptions): Promise<string | null> {
    const { inputLabel, mustEqual, maxLength, ...dialog } = options
    return open(dialog, { inputLabel, mustEqual, maxLength })
}

export const useConfirm = () => confirm
