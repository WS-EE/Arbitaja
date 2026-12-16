import { createRouter, createWebHistory } from 'vue-router';
import { useUserStore } from '@/stores/userStore';
import { ensureAuthRehydrated } from '@/composables/useAuthRehydrate';
import type { PermissionKey } from '@/utils/permissions'

// The login and home pages load with the app; every other page is loaded on first visit
// (keeps ECharts and the admin pages out of the initial download).
import loginView from '@/views/loginView.vue';
import notFoundView from '@/views/notFoundView.vue';

import homeView from '@/views/userViews/homeView.vue';
import userView from '@/views/userView.vue';
const userProfileView = () => import('@/views/userViews/userProfileView.vue');

const adminView = () => import('@/views/adminView.vue');
const competitionAdminLayout = () => import('@/views/competitionAdmin/competitionAdminLayout.vue');

import LoginPage from '@/components/login/LoginPage.vue';
const SignupPage = () => import('@/components/login/SignupPage.vue');

const singupApproveView = () => import('@/views/adminViews/Users/singupApproveView.vue');

const schoolView = () => import('@/views/adminViews/Users/schoolView.vue');
const AdminUsersView = () => import('@/views/adminViews/Users/adminUsersView.vue');
const editUserProfile = () => import('@/views/adminViews/Users/editUserProfile.vue');

const adminCompetitionsView = () => import('@/views/adminViews/competitions/adminCompetitionsView.vue');
const competitionShow = () => import('@/views/competitionViews/competitionShow.vue');
const competitionScoreChanges = () => import('@/views/competitionViews/competitionScoreChanges.vue');

const addCompetitionView = () => import('@/views/adminViews/competitions/addCompetitionView.vue');

const adminRolesView = () => import('@/views/adminViews/roles/adminRolesView.vue');
const editRolesView = () => import('@/views/adminViews/roles/editRolesView.vue');
const addRoleView = () => import('@/views/adminViews/roles/addRoleView.vue');

const adminCriteriasView = () => import('@/views/adminViews/criterias/adminCriteriasView.vue');
const addCriteriaView = () => import('@/views/adminViews/criterias/addCriteriaView.vue');
const editCriteriaView = () => import('@/views/adminViews/criterias/editCriteriaView.vue');

const addUserView = () => import('@/views/adminViews/Users/addUserView.vue');

const competitionAdminListView = () => import('@/views/competitionAdmin/competitionAdminListView.vue');
const competitionAdminView = () => import('@/views/competitionAdmin/competitionAdminView.vue');

declare module 'vue-router' {
    interface RouteMeta {
        requiresAuth?: boolean
        requiresPrivilege?: PermissionKey
        /** The key, held globally or in at least one competition. */
        requiresPrivilegeInAnyScope?: PermissionKey
        /** The key, held in the competition of the route's :id (or globally). */
        requiresCompetitionPrivilege?: PermissionKey
    }
}

const router = createRouter({
    history: createWebHistory(),
    routes: [
        {
            path: '/login',
            name: 'login',
            component: loginView,
            redirect: '/login/1',
            children: [
                {
                    path: '/login/1',
                    name: 'loginMenu',
                    component: LoginPage
                },
                {
                    path: '/login/2',
                    name: 'signupMenu',
                    component: SignupPage
                },
            ]
        },
        {
            path: '/',
            name: 'user',
            component: userView,
            redirect: '/home',
            children:[
                {
                    path: '/home',
                    name: 'home',
                    component: homeView 
                },
                {
                    path: '/userProfile',
                    name: 'userProfile',
                    component: userProfileView,
                    meta: { requiresAuth: true }
                },
                {
                    path: '/competition/:id',
                    name: 'userCompetitionShow',
                    component: competitionShow
                },
                {
                    // Spec 0024: VIEW_SCORING_HISTORY in the competition, which the backend checks per request.
                    path: '/competition/:id/score-changes',
                    name: 'competitionScoreChanges',
                    component: competitionScoreChanges,
                    meta: { requiresAuth: true }
                },
            ]
        },
        {
            // Spec 0030: a competition's competitors, criteria, checks and agents, for organisers too. ACCESS_COMPETITION_ADMIN is
            // scopable, unlike ACCESS_ADMIN_PANEL (decisions/0013.*, 0031.*), so this isn't under /admin/.
            path: '/competition-admin/',
            component: competitionAdminLayout,
            meta: { requiresAuth: true },
            children: [
                {
                    path: '',
                    name: 'competitionAdminList',
                    component: competitionAdminListView,
                    meta: { requiresPrivilegeInAnyScope: 'ACCESS_COMPETITION_ADMIN' },
                    // Admins have one list of competitions: Admin → Competitions.
                    beforeEnter: () => (useUserStore().hasPrivilege('ACCESS_ADMIN_PANEL') ? '/admin/competitions' : true),
                },
                {
                    path: ':id',
                    name: 'competitionAdmin',
                    component: competitionAdminView,
                    meta: { requiresCompetitionPrivilege: 'ACCESS_COMPETITION_ADMIN' },
                },
            ],
        },
        {
            path: '/admin/',
            name: 'admin',
            redirect: '/admin/competitions',
            component: adminView,
            meta: { requiresPrivilege: 'ACCESS_ADMIN_PANEL' },
            children: [
                {
                    path: 'competitions/',
                    name: 'adminCompetiton',
                    component: adminCompetitionsView
                },
                {
                    path: 'competition/',
                    name: 'adminShowCompetiton',
                    children: [
                        // The admin copy of the competition page was the same page: send old links there.
                        {
                            path: 'get/:id',
                            redirect: to => `/competition/${to.params.id}`
                        },
                        // Old addresses: the edit form and these editors are now tabs of the competition admin page.
                        {
                            path: 'edit/:id',
                            redirect: to => ({ path: `/competition-admin/${to.params.id}`, query: { tab: 'details' } })
                        },
                        {
                            path: 'edit/competitors/:id',
                            redirect: to => ({ path: `/competition-admin/${to.params.id}`, query: { tab: 'competitors' } })
                        },
                        {
                            path: 'edit/criterias/:id',
                            redirect: to => ({ path: `/competition-admin/${to.params.id}`, query: { tab: 'criteria' } })
                        },
                        {
                            path: 'new',
                            name: 'addCompetition',
                            component: addCompetitionView
                        },
                    ]
                },
                {
                    path: 'schools',
                    name: 'adminSchools',
                    component: schoolView
                },
                {
                    path: 'criteria/',
                    name: 'adminCriteria',
                    children: [
                        {
                            path: '',
                            name: 'adminCriteriaList',
                            component: adminCriteriasView
                        },
                        {
                            path: 'new',
                            name: 'addCriteria',
                            component: addCriteriaView
                        },
                        {
                            path: 'edit/:id',
                            name: 'editCriteria',
                            component: editCriteriaView
                        },
                    ]
                },
                {
                    path: 'users/',
                    name: 'adminUsers',
                    redirect: '/admin/users/signup',
                    children: [
                        {
                            path: 'user',
                            name: 'adminUsersUser',
                            component: AdminUsersView,
                        },
                        {
                            path: 'user_new',
                            name: 'adminUsersUserNew',
                            component: addUserView
                        },
                        {
                            path: 'user_edit/:id',
                            name: 'adminUsersUserEdit',
                            component: editUserProfile
                        },
                        {
                            path: 'role',
                            name: 'adminUsersRole',
                            component: adminRolesView
                        },
                        {
                            path: 'role_new',
                            name: 'adminUsersRoleNew',
                            component: addRoleView
                        },
                        {
                            path: 'role_edit/:id',
                            name: 'adminUsersRoleEdit',
                            component: editRolesView
                        },
                        {
                            path: 'signup',
                            name: 'adminUsersSignup',
                            component: singupApproveView,
                        },
                    ]
                },
                {
                    path: 'audit',
                    name: 'adminAuditLog',
                    component: () => import('@/views/adminViews/audit/auditLogView.vue'),
                    meta: { requiresPrivilege: 'VIEW_AUDIT_LOG' },
                },
                {
                    path: 'separation-of-duties',
                    name: 'adminSeparationOfDuties',
                    component: () => import('@/views/adminViews/roles/sodConstraintsView.vue'),
                    meta: { requiresPrivilege: 'VIEW_ROLES' },
                },
                {
                    path: 'api-keys',
                    name: 'adminApiKeys',
                    component: () => import('@/views/adminViews/apiKeys/adminApiKeysView.vue'),
                    meta: { requiresPrivilege: 'MANAGE_API_KEYS' },
                },
                {
                    path: 'builtin-agent',
                    name: 'adminBuiltinAgent',
                    component: () => import('@/views/adminViews/builtinAgent/builtinAgentView.vue'),
                    meta: { requiresPrivilege: 'MANAGE_BUILTIN_AGENT' },
                },
            ]
        },
        {
            path: '/:catchAll(.*)',
            name: 'not-found',
            component: notFoundView
        }
    ]
});

router.beforeEach(async (to) => {
    const store = useUserStore()

    const requiresAuth = to.matched.some((record) => Boolean(record.meta.requiresAuth
        || record.meta.requiresPrivilege || record.meta.requiresPrivilegeInAnyScope
        || record.meta.requiresCompetitionPrivilege))

    if (requiresAuth) {
        await ensureAuthRehydrated({
            force: !store.id,
        })
    }

    if (requiresAuth && !store.id) {
        return {
            path: '/login',
            query: {
                redirect: to.fullPath,
            },
        }
    }

    // Every matched route's key counts: a child's meta replaces its parent's in to.meta, so
    // /admin/audit needs ACCESS_ADMIN_PANEL (parent) and VIEW_AUDIT_LOG (child).
    const competitionId = Number(to.params.id)
    const missingPrivilege = to.matched.some((record) =>
        (record.meta.requiresPrivilege && !store.hasPrivilege(record.meta.requiresPrivilege))
        || (record.meta.requiresPrivilegeInAnyScope && !store.hasPrivilegeInAnyScope(record.meta.requiresPrivilegeInAnyScope))
        || (record.meta.requiresCompetitionPrivilege
            && !(Number.isInteger(competitionId) && store.hasPrivilege(record.meta.requiresCompetitionPrivilege, competitionId)))
    )
    if (missingPrivilege) {
        return {
            path: '/',
            query: { forbidden: '1' },
        }
    }

    return true
})

export default router