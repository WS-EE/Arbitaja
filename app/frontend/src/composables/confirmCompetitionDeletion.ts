import { ask } from '@/composables/useConfirm'
import type { CompetitionResponse } from '@/services/api'

export function confirmCompetitionDeletion(competition: CompetitionResponse) {
    return ask({
        title: 'Delete competition',
        message: competition.archived_at
            ? `Delete '${competition.name}'? If it has scores, you can restore it until the purge. Otherwise, deletion is permanent.`
            : `Delete '${competition.name}' permanently? If it has scores, archive it first.`,
        inputLabel: 'Type the competition name to confirm deletion',
        mustEqual: competition.name,
        confirmLabel: 'Delete',
        variant: 'danger',
    })
}
