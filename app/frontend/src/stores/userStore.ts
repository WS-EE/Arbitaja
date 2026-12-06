import { defineStore } from 'pinia'
import { UserProfileResponse } from '@/services/api'

/**
 * The logged-in user's profile; `id === 0` with no username/personal data means
 * "not logged in", which is why those fields are optional here but required in
 * the API's UserProfileResponse.
 */
export type UserState = Omit<UserProfileResponse, 'username' | 'personal_data'> & {
  username?: UserProfileResponse['username']
  personal_data?: UserProfileResponse['personal_data']
}

export const useUserStore = defineStore('user', {
  state: (): UserState => ({
    id: 0,
    username: undefined,
    roles: [],
    permissions: [],
    personal_data: undefined,
  }),

  actions: {
    setUserAuthorization(data: UserProfileResponse): void {
      this.id = data.id
      this.username = data.username
      this.roles = data.roles
      this.permissions = data.permissions
      this.personal_data = data.personal_data
    },
    clearUserAuthorization(): void {
      this.id = 0
      this.username = undefined
      this.roles = []
      this.permissions = []
      this.personal_data = undefined
    },
  },

  getters: {
    hasPrivilege: (state: UserState) => (privilege: string): boolean => {
      if (!state.permissions) return false
      return state.permissions.some(auth => auth === privilege)
    },
    isAuthenticated: (state: UserState): boolean => state.id !== 0,
  },
})
