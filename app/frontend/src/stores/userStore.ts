import { defineStore } from 'pinia'
import { SessionResponse, UserProfileResponse } from '@/services/api'
import type { PermissionKey } from '@/utils/permissions'

/**
 * The logged-in user's profile; `id === 0` with no username/personal data means
 * "not logged in", which is why those fields are optional here but required in
 * the API's UserProfileResponse.
 */
export type UserState = Omit<UserProfileResponse, 'username' | 'personal_data' | 'login_enabled'> & {
  username?: UserProfileResponse['username']
  personal_data?: UserProfileResponse['personal_data']
  /**
   * Keys per competition id, only for competitions where they differ from `permissions`
   * (a competition-scoped role, or the conflict-of-interest rule): GET /v2/user/me/session.
   */
  competitionPermissions: Record<string, string[]>
  /** Roles from dynamic separation-of-duties sets: the navigation bar's role switcher. */
  switchableRoles: SessionResponse['switchable_roles']
  activeRoleIds: number[]
}

export const useUserStore = defineStore('user', {
  state: (): UserState => ({
    id: 0,
    username: undefined,
    roles: [],
    permissions: [],
    personal_data: undefined,
    competitionPermissions: {},
    switchableRoles: [],
    activeRoleIds: [],
  }),

  actions: {
    setUserAuthorization(data: UserProfileResponse): void {
      this.id = data.id
      this.username = data.username
      this.roles = data.roles
      this.permissions = data.permissions
      this.personal_data = data.personal_data
    },
    /**
     * The session's keys replace the profile's: GET /v2/user/auth lists the direct keys of every
     * role (competition roles included, inherited keys and inactive roles not), while the session
     * holds what CheckAccess really allows.
     */
    applySession(session: SessionResponse): void {
      this.permissions = session.permissions
      this.competitionPermissions = session.competition_permissions
      this.switchableRoles = session.switchable_roles
      this.activeRoleIds = session.active_role_ids
    },
    /**
     * When the session's keys couldn't be loaded: keep who is logged in, but hold no keys rather than the
     * profile's, which would show buttons the backend refuses and hide competition roles (fail closed).
     */
    clearSessionPermissions(): void {
      this.permissions = []
      this.competitionPermissions = {}
      this.switchableRoles = []
      this.activeRoleIds = []
    },
    clearUserAuthorization(): void {
      this.id = 0
      this.username = undefined
      this.roles = []
      this.permissions = []
      this.personal_data = undefined
      this.competitionPermissions = {}
      this.switchableRoles = []
      this.activeRoleIds = []
    },
  },

  getters: {
    /**
     * The same answer as the backend's CheckAccess: pass `competitionId` for anything that
     * belongs to one competition, where scoped roles and the conflict-of-interest rule apply.
     */
    hasPrivilege: (state: UserState) => (privilege: PermissionKey, competitionId?: number | null): boolean => {
      const scoped = competitionId != null ? state.competitionPermissions[String(competitionId)] : undefined
      const keys: readonly string[] = scoped ?? state.permissions ?? []
      return keys.includes(privilege)
    },
    /** True if the key is held globally or in at least one competition (e.g. a judge's RECORD_SCORING_RESULTS). */
    hasPrivilegeInAnyScope: (state: UserState) => (privilege: PermissionKey): boolean =>
      (state.permissions ?? []).some(key => key === privilege)
      || Object.values(state.competitionPermissions).some(keys => keys.includes(privilege)),
    isAuthenticated: (state: UserState): boolean => state.id !== 0,
  },
})
