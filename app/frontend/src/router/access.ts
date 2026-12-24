import type { RouteLocationNormalized } from 'vue-router'
import { useUserStore } from '@/stores/userStore'

export const forbiddenLocation = { path: '/', query: { forbidden: '1' } }

// Check every matched record both on navigation and when permissions change on an open page.
// In route.meta a child's key replaces its parent's, but /admin/audit needs both.
export function missingPrivilege(route: RouteLocationNormalized): boolean {
    const store = useUserStore()
    const competitionId = Number(route.params.id)
    return route.matched.some(({ meta }) =>
        (meta.requiresPrivilege && !store.hasPrivilege(meta.requiresPrivilege))
        || (meta.requiresPrivilegeInAnyScope && !store.hasPrivilegeInAnyScope(meta.requiresPrivilegeInAnyScope))
        || (meta.requiresCompetitionPrivilege
            && !(Number.isInteger(competitionId) && store.hasPrivilege(meta.requiresCompetitionPrivilege, competitionId)))
    )
}
