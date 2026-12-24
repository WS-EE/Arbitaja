/**
 * Competition access in the Details tab and the scoped list. Use the same disposable
 * local stack and Playwright installation as sessionRoles.mjs. Discard its database
 * after the tests. Run with node --test tests/competitionAdmin.mjs.
 */
import { after, test } from 'node:test'
import { randomUUID } from 'node:crypto'
import { chromium, expect } from '@playwright/test'

const { ARBITAJA_TEST_URL: url, ARBITAJA_TEST_ADMIN_PASSWORD: adminPassword } = process.env
if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(url) || !adminPassword) {
    throw new Error('Set ARBITAJA_TEST_URL and ARBITAJA_TEST_ADMIN_PASSWORD for a disposable localhost stack.')
}
const browser = await chromium.launch()
after(() => browser.close())
const password = randomUUID()
const stamp = 'UI' + randomUUID().slice(0, 8)
const exact = (page, name) => page.getByRole('button', { name, exact: true })
const login = async (username, password) => {
    const page = await browser.newPage({ baseURL: url, viewport: { width: 1440, height: 1000 } })
    page.setDefaultTimeout(10000)
    const result = await page.request.post('/api/login-user', { form: { username, password } })
    expect(result.ok(), 'Login status ' + result.status()).toBe(true)
    return page
}
const admin = await login('admin', adminPassword)
async function api(path, data, method = data ? 'POST' : 'GET') {
    const res = await admin.request.fetch('/api/v2/' + path, { method, data })
    expect(res.ok(), method + ' ' + path + ' status ' + res.status()).toBe(true)
    return res.json()
}
const permissions = await api('permissions')
const user = prefix => api('user/admin-create', {
    username: prefix + stamp, full_name: prefix + stamp, email: prefix + stamp + '@example.com', password
})
const role = (prefix, keys) => api('roles/create', {
    name: prefix + stamp, assignable_scope: 'global',
    permissionIds: keys.map(key => permissions.find(p => p.key === key).id)
})
const assign = (userId, roleId, competitionId) =>
    api('user/' + userId + '/roles', { role_id: roleId, competition_id: competitionId })
const create = (name, organizerId) => api('competition', {
    name: name + stamp, organizer_id: organizerId, publish_scores: false,
    start_time: new Date(Date.now() - 3600000).toISOString(),
    end_time: new Date(Date.now() + 3600000).toISOString()
})
const initial = await user('Initial')
const selected = await user('Selected')
const keys = ['ACCESS_COMPETITION_ADMIN', 'MANAGE_COMPETITIONS', 'ASSIGN_ROLES', 'VIEW_USERS', 'VIEW_ROLES']
const organiserGrants = ['ARCHIVE_COMPETITIONS', 'VIEW_UNPUBLISHED_RESULTS', 'VIEW_SCORING_HISTORY',
    'VIEW_SCORING_CHECKS', 'MANAGE_SCORING_CHECKS', 'MANAGE_SCORING_AGENTS', 'VIEW_SCORING_RESULTS']
const open = (page, path) => page.goto(path, { waitUntil: 'networkidle' })

async function fixture(prefix, { dynamic = [], limited = false } = {}) {
    const manager = await user(prefix)
    const competition = await create(prefix, initial.id)
    const grants = limited ? keys : [...keys, ...organiserGrants]
    const stable = await role('Base' + prefix, grants.filter(k => !dynamic.includes(k)))
    await assign(manager.id, stable.id)
    let change
    if (dynamic.length) {
        change = await role('Switch' + prefix, dynamic)
        const alt = await role('Other' + prefix, ['VIEW_SCHOOLS'])
        await api('sod-constraints', { name: prefix + stamp, kind: 'dynamic', cardinality: 2, role_ids: [change.id, alt.id] })
        await assign(manager.id, change.id)
    }
    const page = await login(manager.username, password)
    const path = '/competition-admin/' + competition.id
    const picker = page.locator('.btn-group .dropdown-toggle')
    const check = page.locator('#makeOrganiser')
    const choices = page.locator('.btn-group ul li button')
    const assignments = []
    page.on('response', r => {
        if (r.request().method() === 'POST' && /\/user\/\d+\/roles$/.test(r.url())) assignments.push(r.status())
    })
    await open(page, path)
    await expect(picker).toContainText(initial.username)
    async function toggle(active) {
        const box = page.locator('#active-role-' + change.id)
        if (!await box.isVisible()) await page.getByRole('button', { name: /Roles/ }).click()
        const response = page.waitForResponse(r => r.url().endsWith('/active-roles'))
        await box.press('Space')
        expect((await response).status()).toBe(200)
        await expect(box).toBeChecked({ checked: active })
        await box.press('Escape')
        const session = await (await page.request.get('/api/v2/user/me/session')).json()
        for (const key of dynamic) expect(session.permissions.includes(key)).toBe(active)
    }
    async function select(contact) {
        await picker.click()
        await exact(page, contact.username).click()
        await expect(picker).toContainText(contact.username)
    }
    async function save() {
        const saved = page.waitForResponse(r => r.request().method() === 'PUT' && r.url().endsWith('/competition/' + competition.id))
        await page.getByRole('button', { name: /^Save/ }).click()
        const response = await saved
        expect(response.status()).toBe(200)
        const stored = await response.json()
        const alert = page.getByRole('alert')
        await expect(alert).toBeVisible()
        await page.waitForLoadState('networkidle')
        const alertText = await alert.innerText()
        const recipients = []
        for (const contact of [initial, selected]) {
            const roles = await api('user/' + contact.id + '/roles')
            if (roles.some(r => r.competition_id === competition.id && r.role_name === 'organiser')) {
                recipients.push(contact.username)
            }
        }
        return { recipients, alertText, assignments, stored }
    }
    return { page, check, picker, choices, select, toggle, save, competition }
}

test('Explicit selection grants the intended role', async () => {
    const f = await fixture('Control')
    await f.select(selected)
    await f.check.check()
    expect((await f.save()).recipients).toEqual([selected.username])
})

test('Activating the manager permissions populates the open form', async () => {
    const f = await fixture('Gain', { dynamic: ['VIEW_USERS', 'VIEW_ROLES'] })
    await f.toggle(true)
    await expect(f.picker).toBeEnabled()
    await expect(f.check).toBeVisible()
    await f.select(selected)
})

test('Switching off VIEW_USERS removes the cached organizer choices', async () => {
    const f = await fixture('Remove', { dynamic: ['VIEW_USERS'] })
    await f.toggle(true)
    await f.select(selected)
    await f.check.check()
    await f.toggle(false)
    expect((await f.page.request.get('/api/v2/user?size=500')).status()).toBe(403)
    await expect(f.picker).toBeDisabled()
    await expect(f.choices).toHaveCount(0)
    await expect(f.picker).toContainText(initial.username)
    await expect(f.check).not.toBeChecked()
})

test('Switching off VIEW_ROLES cannot leave a hidden grant for a different contact', async () => {
    const f = await fixture('Hide', { dynamic: ['VIEW_ROLES'] })
    await f.toggle(true)
    await f.check.check()
    await f.toggle(false)
    await expect(f.check).toHaveCount(0)
    expect((await f.page.request.get('/api/v2/roles')).status()).toBe(403)
    await f.select(selected)
    const result = await f.save()
    expect(result.stored.organizer.id).toBe(selected.id)
    expect(result.recipients).toEqual([])
    expect(result.assignments).toEqual([])
})

test('A role change during the competition save cancels the pending grant', async () => {
    const f = await fixture('Pending', { dynamic: ['VIEW_ROLES'] })
    await f.toggle(true)
    await f.select(selected)
    await f.check.check()
    // Let the server save the edit. Delay its response until the role change takes effect.
    const release = Promise.withResolvers()
    const path = '**/api/v2/competition/' + f.competition.id
    await f.page.route(path, async route => {
        const response = await route.fetch()
        await release.promise
        await route.fulfill({ response })
    }, { times: 1 })
    const request = f.page.waitForRequest(path)
    const saved = f.save()
    try {
        expect((await request).method()).toBe('PUT')
        await expect(f.check).toBeDisabled()
        await f.toggle(false)
        await expect(f.check).toHaveCount(0)
    } finally {
        release.resolve()
    }
    const result = await saved
    expect(result.stored.organizer.id).toBe(selected.id)
    expect(result.assignments).toEqual([])
    expect(result.recipients).toEqual([])
    expect(result.alertText).toContain('permissions changed')
})

test('Selecting another contact cancels the previous role request', async () => {
    const f = await fixture('Change')
    await f.check.check()
    await f.select(selected)
    await expect(f.check).not.toBeChecked()
    expect((await f.save()).assignments).toEqual([])
})

test('Discard cancels the role request before a name-only save', async () => {
    const f = await fixture('Discard')
    await f.select(selected)
    await f.check.check()
    await f.page.getByRole('button', { name: /Discard/ }).click()
    await expect(f.picker).toContainText(initial.username)
    await expect(f.check).not.toBeChecked()
    await f.page.locator('#fullName').fill('Renamed' + stamp)
    const result = await f.save()
    expect(result.stored.name).toBe('Renamed' + stamp)
    expect(result.stored.organizer.id).toBe(initial.id)
    expect(result.assignments).toEqual([])
    expect(result.recipients).toEqual([])
})

test('A refused grant is explained even when the competition edit succeeds', async () => {
    const f = await fixture('Limited', { limited: true })
    await f.select(selected)
    await f.check.check()
    const result = await f.save()
    expect(result.stored.organizer.id).toBe(selected.id)
    expect(result.recipients).toEqual([])
    expect(result.assignments).toEqual([403])
    expect(result.alertText).toContain("The competition was saved, but the organiser role wasn't given.")
})

test('An organiser with live and deleted assignments can open the competition list cleanly', async () => {
    const manager = await user('Scoped')
    const archived = await create('Deleted', initial.id), live = await create('Live', initial.id)
    const roleId = (await api('roles?search=organiser')).content.find(r => r.name === 'organiser').id
    for (const c of [archived, live]) await assign(manager.id, roleId, c.id)
    const school = await api('schools', { name: stamp })
    const competitor = await api('competitor', {
        alias: stamp, full_name: stamp, email: stamp + '@example.com',
        school_id: school.id, public_display_name_type: 1, competition_id: archived.id
    })
    const criterion = await api('scoring/criteria', { name: stamp, is_manual: true, total_points: 10, competition_id: archived.id })
    await api('scoring/history/competition/' + archived.id, { competitor_id: competitor.id, criteria_id: criterion.id, points: 2 })
    const path = 'competition/' + archived.id
    await api(path, {
        name: archived.name, organizer_id: initial.id, start_time: archived.start_time, publish_scores: true,
        end_time: new Date(Date.now() - 1).toISOString()
    }, 'PUT')
    await api(path + '/archive', null, 'POST')
    await api(path + '?competition_name=' + encodeURIComponent(archived.name), null, 'DELETE')
    const page = await login(manager.username, password)
    await open(page, '/competition-admin')
    await expect(page.getByRole('row').filter({ hasText: live.name })).toBeVisible()
    await expect(page.getByRole('row').filter({ hasText: archived.name })).toHaveCount(0)
    await expect(page.getByRole('alert')).toHaveCount(0)
})
