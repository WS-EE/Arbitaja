/**
 * Decisions 0008, 0015, 0027 and 0031. Use a disposable local stack. This creates users,
 * roles, dynamic constraints, competitions and a score. Discard its database afterwards.
 * From app/frontend, export ARBITAJA_TEST_URL (e.g. http://localhost:3000) and
 * ARBITAJA_TEST_ADMIN_PASSWORD for that stack, then run
 *
 *   npm install --prefix tests --no-save --no-package-lock @playwright/test@1.66.1
 *   ./tests/node_modules/.bin/playwright install chromium
 *   node tests/sessionRoles.mjs
 */
import { randomUUID } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { chromium, expect } from '@playwright/test'

const { ARBITAJA_TEST_URL: url, ARBITAJA_TEST_ADMIN_PASSWORD: adminPassword } = process.env
if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(url) || !adminPassword) {
    throw new Error('Set ARBITAJA_TEST_URL and ARBITAJA_TEST_ADMIN_PASSWORD for a disposable localhost stack')
}
const button = (page, name) => page.getByRole('button', { name, exact: true })
const heading = (page, name) => page.getByRole('heading', { name, exact: true })

async function login(browser, username, password) {
    const context = await browser.newContext({ baseURL: url, viewport: { width: 1440, height: 1000 } })
    const page = await context.newPage()
    await page.goto('/login/1')
    await page.getByPlaceholder('Username').fill(username)
    await page.getByPlaceholder('Password').fill(password)
    await button(page, 'Login').click()
    await page.waitForURL(u => !u.pathname.startsWith('/login'))
    return page
}

function adminApi(admin) {
    return async (path, data) => {
        const response = await admin.request.fetch('/api/v2/' + path, data ? { method: 'POST', data } : {})
        expect(response.ok(), path + ' returned HTTP ' + response.status()).toBe(true)
        return response.json()
    }
}

async function testSuggestedManager(browser, admin) {
    const guide = await readFile(new URL('../../../docs/admin/users-roles-permissions.md', import.meta.url), 'utf8')
    const row = guide.split('\n').find(line => line.startsWith('| Competition manager (global) |'))
    expect(row, 'The guide must list the suggested global competition manager').toBeDefined()
    const api = adminApi(admin)
    const permissions = await api('permissions')
    const name = 'Manager' + randomUUID().slice(0, 8)
    const password = randomUUID()
    const user = await api('user/admin-create', {
        username: name, full_name: name, email: name + '@example.com', password
    })
    async function grant(label, keys) {
        const role = await api('roles/create', {
            name: label + name, assignable_scope: 'global',
            permissionIds: keys.map(key => permissions.find(p => p.key === key).id)
        })
        await api('user/' + user.id + '/roles', { role_id: role.id })
    }
    await grant('Guide', [...row.matchAll(/`([A-Z_]+)`/g)].map(match => match[1]))
    const page = await login(browser, name, password)
    await page.goto('/admin/competition/new')
    await page.locator('#fullName').fill(name)
    await page.locator('#start_time').fill('2026-12-15T10:00')
    await page.locator('#end_time').fill('2026-12-16T12:00')
    await page.locator('.btn-group .dropdown-toggle').click()
    await button(page, name).click()
    await expect(page.locator('#makeOrganiser')).toHaveCount(0)
    await page.getByRole('button', { name: /^Save/ }).click()
    await expect(page).toHaveURL(/competition-admin\/[0-9]+/)
    await expect(page.locator('#publish_scores')).toBeVisible()

    await page.goto('/admin/competitions')
    await page.getByPlaceholder('Search competitions...').fill(name)
    await page.getByRole('row').filter({ hasText: name }).getByRole('link', { name: 'Edit' }).click()
    await expect(page.locator('#fullName')).toHaveValue(name)
    await page.locator('#fullName').fill(name + ' updated')
    await page.getByRole('button', { name: /^Save/ }).click()
    await expect(page.getByRole('alert')).toContainText('Successfully saved')
    await page.reload()
    await expect(page.locator('#fullName')).toHaveValue(name + ' updated')

    // Selecting a contact is separate from permission to give that user the organiser role.
    await grant('Assign', ['ASSIGN_ROLES'])
    await page.reload({ waitUntil: 'networkidle' })
    await expect(page.locator('#makeOrganiser')).toHaveCount(0)
    await grant('View', ['VIEW_ROLES'])
    await page.reload()
    await expect(page.getByLabel('Make this person the organiser')).toBeVisible()
    await page.context().close()
    console.log('PASS 0008 The suggested competition manager can create and edit. The organiser checkbox needs both role permissions')
}

async function setup(admin) {
    const api = adminApi(admin)
    const name = 'Test' + randomUUID().slice(0, 8)
    const password = randomUUID()
    const user = await api('user/admin-create', {
        username: name, full_name: 'Role Tester', email: name + '@example.com', password
    })
    const school = await api('schools', { name })
    const start_time = new Date(Date.now() - 3600000).toISOString()
    const { id } = await api('competition', {
        name, organizer_id: user.id, publish_scores: false, start_time,
        end_time: new Date(Date.now() + 3600000).toISOString()
    })
    const competitor = await api('competitor', {
        alias: name, full_name: 'Competitor', email: 'participant' + name + '@example.com',
        school_id: school.id, public_display_name_type: 2, competition_id: id
    })
    const criterion = await api('scoring/criteria', {
        name, is_manual: true, total_points: 10, competition_id: id
    })
    const historyPath = 'scoring/history/competition/' + id
    const reason = 'Recorded ' + name
    await api(historyPath, {
        competitor_id: competitor.id, criteria_id: criterion.id, points: 5, reason
    })

    const permissions = await api('permissions')
    const role = async (prefix, key, scope = 'competition') => {
        const created = await api('roles/create', {
            name: prefix + name, assignable_scope: scope,
            permissionIds: [permissions.find(p => p.key === key).id]
        })
        await api('user/' + user.id + '/roles', {
            role_id: created.id, competition_id: scope === 'competition' ? id : undefined
        })
        return created.id
    }
    // Keep the Details form's permission while removing the route's separate permission.
    await role('manage', 'MANAGE_COMPETITIONS')
    const access = await role('open', 'ACCESS_COMPETITION_ADMIN')
    const history = await role('history', 'VIEW_SCORING_HISTORY')
    const checks = await role('checks', 'VIEW_SCORING_CHECKS')
    const panel = await role('panel', 'ACCESS_ADMIN_PANEL', 'global')
    const audit = await role('audit', 'VIEW_AUDIT_LOG', 'global')
    const restore = await role('restore', 'RESTORE_COMPETITIONS', 'global')
    await api('sod-constraints', {
        name, kind: 'dynamic', cardinality: 3, role_ids: [access, history, checks, panel, audit, restore]
    })
    return { id, name, start_time, organizer_id: user.id, username: user.username, password,
        access, history, checks, panel, audit, restore,
        historyPath: '/api/v2/' + historyPath, reason }
}

// Run the real request and release its response at a controlled point in the test.
async function holdResponse(page, pattern) {
    const release = Promise.withResolvers()
    // Keep interception active while other responses are still held on the same page.
    // Later session reads must reach the server immediately.
    let waiting = true
    let response
    await page.route(pattern, async route => {
        if (!waiting) return route.continue()
        waiting = false
        response = await route.fetch()
        await release.promise
        await route.fulfill({ response })
    })
    return {
        async ready() {
            await expect.poll(() => response?.status(), { message: pattern }).toBe(200)
            return response
        },
        async deliver() {
            const delivered = page.waitForResponse(pattern)
            release.resolve()
            await (await delivered).finished()
        }
    }
}

async function pressRole(page, role) {
    const box = page.locator('#active-role-' + role)
    const roles = page.getByRole('button', { name: /Roles/ })
    if (!await box.isVisible()) await roles.click()
    await expect(box).toBeVisible()
    await expect(box).toBeEnabled()
    await box.press('Space')
    return { box, roles }
}

async function toggle(page, role, expectedStatus = 200) {
    const changed = page.waitForResponse(r => r.request().method() === 'PUT' && r.url().endsWith('/active-roles'))
    const { box, roles } = await pressRole(page, role)
    const response = await changed
    expect(response.status()).toBe(expectedStatus)
    await expect(roles).toBeEnabled()
    if (expectedStatus === 409) {
        const alert = page.getByRole('alert')
        await expect(alert).toContainText((await response.json()).message)
        await expect(box).not.toBeChecked()
        await alert.getByRole('button', { name: 'Close' }).click()
        return
    }
    const session = await response.json()
    await expect(box).toBeChecked({ checked: session.active_role_ids.includes(role) })
    return session
}

async function testRoutes(page, { id, access, panel, audit }) {
    const otherTab = await page.context().newPage()
    await toggle(page, access)
    // On a direct link startup and the navigation guard must share one session load.
    let sessionLoads = 0
    const countSession = request => {
        if (request.url().endsWith('/user/me/session')) sessionLoads++
    }
    page.on('request', countSession)
    await page.goto('/competition-admin/' + id)
    await expect(page.locator('#publish_scores')).toBeVisible()
    page.off('request', countSession)
    expect(sessionLoads).toBe(1)
    await otherTab.goto('/competition-admin')
    await expect(otherTab.getByPlaceholder('Search competitions...')).toBeVisible()
    const session = await toggle(page, access)
    expect(session.competition_permissions[id]).toContain('MANAGE_COMPETITIONS')
    expect(session.competition_permissions[id]).not.toContain('ACCESS_COMPETITION_ADMIN')
    await expect(page.locator('#publish_scores')).toHaveCount(0)
    await expect(page).toHaveURL(/forbidden=1/)
    await expect(otherTab).toHaveURL(/forbidden=1/)
    await page.goto('/competition-admin/' + id)
    await expect(page).toHaveURL(/forbidden=1/)
    console.log('PASS 0031 Removing page access closes Details and the list in another tab')

    // The global parent key and the child key are both required on the open page.
    await toggle(page, panel)
    await toggle(page, audit)
    for (const role of [audit, panel]) {
        await otherTab.goto('/admin/audit')
        await expect(heading(otherTab, 'Audit log')).toBeVisible()
        await toggle(page, role)
        await expect(otherTab).toHaveURL(/forbidden=1/)
        await expect(heading(otherTab, 'Audit log')).toHaveCount(0)
        if (role === audit) await toggle(page, audit)
    }
    await toggle(page, audit)
    await otherTab.close()
    console.log('PASS 0015 Removing either the parent or child key closes an open admin page')
}

async function testDashboard(page, { id, access, history, checks, historyPath, reason }) {
    await toggle(page, checks)
    await toggle(page, history)
    await page.goto('/competition/' + id)
    const note = page.getByText(reason, { exact: false })
    await button(page, 'Score history').click()
    await expect(note).toBeVisible()
    // The third role conflicts with the two already active in this competition.
    await toggle(page, access, 409)
    await expect(note).toBeVisible()
    await expect(button(page, 'Checks')).toBeVisible()
    console.log('PASS 0015 A rejected keyboard switch leaves the confirmed roles and pane intact')
    const changes = await page.context().newPage()
    await changes.goto('/competition/' + id + '/score-changes')
    await expect(heading(changes, 'Score changes')).toBeVisible()
    await toggle(page, history)
    await expect(note).toHaveCount(0)
    await expect(button(page, 'Score history')).toHaveCount(0)
    await expect(button(page, 'Checks')).toBeVisible()
    await expect(changes).toHaveURL(/forbidden=1/)
    await changes.close()
    console.log('PASS 0015 History and Score changes close while Checks remains available')

    // Delay the real authorized response until a new GET has already been denied.
    await toggle(page, history)
    const pending = await holdResponse(page, '**' + historyPath + '?*')
    await button(page, 'Score history').click()
    expect(await (await pending.ready()).text()).toContain(reason)
    await toggle(page, history)
    expect((await page.request.get(historyPath)).status()).toBe(403)
    await expect(heading(page, 'Score history')).toHaveCount(0)
    await pending.deliver()
    await expect(note).toHaveCount(0)
    await expect(button(page, 'Checks')).toBeVisible()
    console.log('PASS 0015 A late authorized history response cannot repopulate the page')

    await toggle(page, history)
    await button(page, 'Checks').click()
    await expect(heading(page, 'Checks')).toBeVisible()
    await toggle(page, checks)
    expect((await page.request.get('/api/v2/scoring/competition/' + id + '/check-runs')).status()).toBe(403)
    await expect(button(page, 'Checks')).toHaveCount(0)
    await expect(heading(page, 'Checks')).toHaveCount(0)
    await expect(button(page, 'Score history')).toBeVisible()
    console.log('PASS 0015 Checks closes while Score history remains available')
}

async function testConcurrentSwitches(browser, fixture, role, delayRefresh) {
    const { username, password, id, audit, access, reason, historyPath } = fixture
    const page = await login(browser, username, password)
    await toggle(page, role)
    const other = await page.context().newPage()
    await other.goto('/home', { waitUntil: 'networkidle' })
    const admin = role === access
    const protectedContent = admin ? page.locator('#publish_scores') : page.getByText(reason)
    await page.goto((admin ? '/competition-admin/' : '/competition/') + id, { waitUntil: 'networkidle' })
    if (!admin) await button(page, 'Score history').click()
    await expect(protectedContent).toBeVisible()

    // Both switches succeed. Tab B removes the role before tab A receives its PUT response.
    const put = await holdResponse(page, '**/api/v2/user/me/session/active-roles')
    const refresh = delayRefresh && await holdResponse(page, '**/api/v2/user/me/session')
    const { roles } = await pressRole(page, audit)
    const accepted = await (await put.ready()).json()
    expect(accepted.active_role_ids).toContain(role)
    expect(accepted.active_role_ids).toContain(audit)
    expect((await toggle(other, role)).active_role_ids).toEqual([])
    if (refresh) {
        expect((await (await refresh.ready()).json()).active_role_ids).toEqual([])
    } else {
        await expect(protectedContent).toHaveCount(0)
    }
    await put.deliver()
    await expect(roles).toBeEnabled()
    if (refresh) await refresh.deliver()
    await page.waitForLoadState('networkidle')
    for (const tab of [page, other]) {
        await expect(tab.locator('#active-role-' + role)).toBeChecked({ checked: false })
        await expect(tab.locator('#active-role-' + audit)).toBeChecked({ checked: false })
    }
    await expect(protectedContent).toHaveCount(0)
    if (admin) await expect(page).toHaveURL(/forbidden=1/)
    else expect((await page.request.get(historyPath)).status()).toBe(403)
    await page.context().close()
    console.log('PASS', admin ? '0031 Details' : '0015 History', 'stays closed after concurrent switches,',
        delayRefresh ? 'PUT first' : 'refresh first')
}

async function testDeletedCompetitions(admin, page, { id, name, organizer_id, start_time, panel, restore }) {
    const path = '/api/v2/competition/' + id
    const update = await admin.request.put(path, { data: {
        name, organizer_id, start_time, publish_scores: true, end_time: new Date(Date.now() - 1000).toISOString()
    } })
    expect(update.ok()).toBe(true)
    expect((await admin.request.post(path + '/archive')).status()).toBe(200)
    expect((await admin.request.delete(path + '?competition_name=' + encodeURIComponent(name))).status()).toBe(200)
    await toggle(page, panel)
    await toggle(page, restore)
    const other = await page.context().newPage()
    await other.goto('/admin/competitions')
    const deleted = button(other, 'Deleted')
    const row = other.getByRole('row').filter({ hasText: name })
    await deleted.click()
    await button(row, 'Restore').click()
    const dialog = other.getByRole('dialog', { name: 'Restore the competition' })
    await expect(dialog).toContainText(name)
    const session = await toggle(page, restore)
    expect(session.permissions).toContain('ACCESS_ADMIN_PANEL')
    expect(session.permissions).not.toContain('RESTORE_COMPETITIONS')
    await expect(dialog).toHaveCount(0)
    await expect(deleted).toHaveCount(0)
    await expect(row).toHaveCount(0)
    await expect(other.getByPlaceholder('Search competitions...')).toBeVisible()
    expect((await other.request.get('/api/v2/competition/deleted')).status()).toBe(403)

    // Lose permission while the deleted list is in flight, then regain it without a reload.
    await toggle(page, restore)
    const pending = await holdResponse(other, '**/api/v2/competition/deleted?*')
    await deleted.click()
    expect(await (await pending.ready()).text()).toContain(name)
    await toggle(page, restore)
    await expect(deleted).toHaveCount(0)
    await pending.deliver()
    await toggle(page, restore)
    await expect(deleted).toBeVisible()
    await expect(row).toHaveCount(0)
    await deleted.click()
    await expect(button(row, 'Restore')).toBeVisible()
    console.log('PASS 0027 Removing restore access closes Deleted and discards late results')
}

const browser = await chromium.launch()
try {
    const admin = await login(browser, 'admin', adminPassword)
    // The Users page explicitly refreshes the profile and permissions after it mounts.
    await admin.goto('/admin/users/user', { waitUntil: 'networkidle' })
    await expect(heading(admin, 'Users')).toBeVisible()
    await testSuggestedManager(browser, admin)
    const fixture = await setup(admin)
    const page = await login(browser, fixture.username, fixture.password)
    await testRoutes(page, fixture)
    await testDashboard(page, fixture)
    await page.context().close()
    for (const role of [fixture.history, fixture.access]) {
        for (const delayRefresh of [false, true]) {
            await testConcurrentSwitches(browser, fixture, role, delayRefresh)
        }
    }
    const manager = await login(browser, fixture.username, fixture.password)
    await testDeletedCompetitions(admin, manager, fixture)
} finally {
    await browser.close()
}
