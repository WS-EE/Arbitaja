<script setup lang="ts">
import { computed } from 'vue'
import { RouterView } from 'vue-router'
import adminNavBar from '@/components/admin/adminNavBar.vue'
import navBar from '@/components/generic/navBar.vue'
import { useUserStore } from '@/stores/userStore'

/**
 * Layout of the competition admin pages (spec 0030): admins keep the admin panel's bar, everyone else
 * (organisers and others holding ACCESS_COMPETITION_ADMIN only in their competitions) the main menu.
 */
const userStore = useUserStore()
const isAdmin = computed(() => userStore.hasPrivilege('ACCESS_ADMIN_PANEL'))
</script>

<template>
    <adminNavBar v-if="isAdmin" />
    <navBar v-else />
    <RouterView />
</template>
