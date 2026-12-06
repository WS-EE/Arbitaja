<script setup lang="ts">
import { computed } from 'vue'
import userProfile from '@/components/generic/userEdit/userProfile.vue'
import { UserProfileResponse } from '@/services/api'
import { useUserStore } from '@/stores/userStore'

const store = useUserStore()

// When nobody is logged in the store has no username/personal_data; userProfile
// renders those as empty, as before.
const userParameters = computed<UserProfileResponse>(() => ({
  id: store.id,
  username: store.username,
  roles: store.roles ?? [],
  permissions: store.permissions ?? [],
  personal_data: store.personal_data,
}) as UserProfileResponse)

const onUpdateUserProfile = (userData: UserProfileResponse) => {
  store.setUserAuthorization(userData)
}
</script>

<template>
  <userProfile :user="userParameters" @userUpdate="onUpdateUserProfile" />
</template>
