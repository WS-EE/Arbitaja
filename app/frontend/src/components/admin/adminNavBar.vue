<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import { useUserStore } from '@/stores/userStore';
import { apiClient } from '@/services/api';
import logo from '@/assets/media/logo.svg'

const store = useUserStore();
const route = useRoute();

// The Built-in agent link only where the agent is turned on (spec 0042): its settings answer 404 otherwise.
const builtinAgentOn = ref(false);
onMounted(async () => {
    if (store.hasPrivilege('MANAGE_BUILTIN_AGENT')) {
        builtinAgentOn.value = (await apiClient.scoring.builtinAgent.server()).success;
    }
});

type MenuItem = {
    label: string
    to: string
    /** Hidden when false; the route guard and the backend check the same keys. */
    show?: () => boolean
    /** Paths that also count as this page (its add and edit pages), besides those starting with `to`. */
    alsoActive?: string[]
}
type MenuSection = { label: string; items: MenuItem[] }

// The admin pages by what they hold: competitions and what is scored, the people, who may do what, and the
// server itself. The routes stay where they are; only the menu groups them.
const sections: MenuSection[] = [
    { label: 'Competitions', items: [
        { label: 'All competitions', to: '/admin/competitions', alsoActive: ['/admin/competition/', '/competition-admin'] },
        { label: 'Criteria', to: '/admin/criteria' },
    ] },
    { label: 'People', items: [
        { label: 'Users', to: '/admin/users/user' },
        { label: 'Signup approvals', to: '/admin/users/signup' },
        { label: 'Schools', to: '/admin/schools' },
    ] },
    { label: 'Access', items: [
        { label: 'Roles', to: '/admin/users/role' },
        { label: 'Separation of duties', to: '/admin/separation-of-duties', show: () => store.hasPrivilege('VIEW_ROLES') },
        { label: 'API keys', to: '/admin/api-keys', show: () => store.hasPrivilege('MANAGE_API_KEYS') },
    ] },
    { label: 'System', items: [
        { label: 'Built-in agent', to: '/admin/builtin-agent', show: () => builtinAgentOn.value },
        { label: 'Audit log', to: '/admin/audit', show: () => store.hasPrivilege('VIEW_AUDIT_LOG') },
    ] },
];

const isActive = (item: MenuItem) =>
    [item.to, ...(item.alsoActive ?? [])].some(path => route.path.startsWith(path));

// Only the sections with a page the user may open.
const visibleSections = computed(() => sections
    .map(section => ({ ...section, items: section.items.filter(item => !item.show || item.show()) }))
    .filter(section => section.items.length > 0));
</script>

<template>
    <nav class="navbar navbar-expand-md">
        <div class="container-fluid">
            <RouterLink class="navbar-brand" to="/admin"><img :src="logo" width="30">Arbitaja Admin</RouterLink>
            <button class="navbar-toggler" type="button" data-bs-toggle="offcanvas" data-bs-target="#offcanvasNavbar" aria-controls="offcanvasNavbar" aria-expanded="false" aria-label="Toggle navigation" >
                <span class="navbar-toggler-icon"></span>
            </button>
            <div class="offcanvas offcanvas-end" tabindex="-1" id="offcanvasNavbar" aria-labelledby="offcanvasNavbarLabel">
                <div class="offcanvas-header">
                    <RouterLink class="navbar-brand" to="/home"><img :src="logo" width="30">Arbitaja Admin</RouterLink>
                    <button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
                </div>
                <div class="offcanvas-body">
                    <ul class="navbar-nav">
                        <li v-for="section in visibleSections" :key="section.label" class="nav-item rounded m-1 dropdown text-center">
                            <a :class="['nav-link dropdown-toggle rounded', section.items.some(isActive) ? 'active-item' : '']"
                               href="#" role="button" data-bs-toggle="dropdown" aria-expanded="false">{{ section.label }}</a>
                            <ul class="dropdown-menu">
                                <li v-for="item in section.items" :key="item.to">
                                    <RouterLink :class="['dropdown-item', isActive(item) ? 'active' : '']" :to="item.to">{{ item.label }}</RouterLink>
                                </li>
                            </ul>
                        </li>
                    </ul>
                    <div class="ms-auto flex-row-reverse justify-content-center align-items-center text-center">
                        <RouterLink class="btn btn-outline-dark align-content-center m-1" to="/home">Back to User View</RouterLink>
                    </div>
                </div>
            </div>
        </div>
    </nav>
</template>

<style scoped>
.nav-item:hover {
    background-color: var(--button-dark) !important;
}

.active-item {
    background-color: var(--button-light);
    color: var(--text-dark);
}
</style>