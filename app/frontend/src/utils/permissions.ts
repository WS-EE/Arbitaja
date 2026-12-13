import type { PermissionResponse, UserProfileResponse } from '@/services/api'

/**
 * Every permission key the backend knows (`PermissionCode`), from the generated types (spec 0033). The store's
 * checks and the route meta take it, so a misspelt key fails `npm run build` instead of hiding a button.
 */
export type PermissionKey = UserProfileResponse['permissions'][number]

export interface PermissionGroup {
  objectType: string
  permissions: PermissionResponse[]
}

/** Permissions grouped by object type (`user`, `competition`, …), groups and members sorted by name. */
export const groupByObjectType = (permissions: PermissionResponse[]): PermissionGroup[] => {
  const groups = new Map<string, PermissionResponse[]>()
  for (const permission of permissions) {
    const list = groups.get(permission.object_type) ?? []
    list.push(permission)
    groups.set(permission.object_type, list)
  }
  return [...groups.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([objectType, list]) => ({
      objectType,
      permissions: list.sort((a, b) => a.name.localeCompare(b.name)),
    }))
}

/** `scoring_result` → `Scoring result` */
export const objectTypeLabel = (objectType: string): string => {
  const words = objectType.replace(/_/g, ' ')
  return words.charAt(0).toUpperCase() + words.slice(1)
}

export type RoleScope = 'global' | 'competition' | 'any'

/** Where a role may be assigned (`role.assignable_scope`), for the role editors' select. */
export const roleScopeOptions: { value: RoleScope, label: string }[] = [
  { value: 'global', label: 'Everywhere (global only)' },
  { value: 'competition', label: 'In one competition at a time (like judge)' },
  { value: 'any', label: 'Globally or in one competition' },
]

/**
 * A competition-only role can hold only scopable permissions (the backend refuses the rest);
 * in an `any` role, a non-scopable permission counts only when the role is assigned globally.
 */
export const allowedInScope = (permission: PermissionResponse, scope: RoleScope): boolean =>
  scope !== 'competition' || permission.scopable
