/**
 * Decisions 0015 and 0031. Use a disposable local stack. This creates a user, roles,
 * dynamic constraints and a competition with a score. Discard its database afterwards.
 * From app/frontend, export ARBITAJA_TEST_URL (e.g. http://localhost:3000) and
 * ARBITAJA_TEST_ADMIN_PASSWORD for that stack, then run
 *
 *   npm install --prefix tests --no-save --no-package-lock @playwright/test@1.66.1
 *   ./tests/node_modules/.bin/playwright install chromium
 *   node tests/sessionRoles.mjs
 */
import { randomUUID } from 'node:crypto'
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

async function setup(admin) {
    const api = async (path, data) => {
        const response = await admin.request.fetch('/api/v2/' + path, data ? { method: 'POST', data } : {})
        expect(response.ok(), path + ' returned HTTP ' + response.status()).toBe(true)
        return response.json()
    }
    const name = 'Test' + randomUUID().slice(0, 8)
    const password = randomUUID()
    const user = await api('user/admin-create', {
        username: name, full_name: 'Role Tester', email: name + '@example.com', password
    })
    const school = await api('schools', { name })
    const { id } = await api('competition', {
        name, organizer_id: user.id, publish_scores: false,
        start_time: new Date(Date.now() - 3600000).toISOString(),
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
    await api('sod-constraints', {
        name, kind: 'dynamic', cardinality: 3, role_ids: [access, history, checks, panel, audit]
    })
    return { id, username: user.username, password, access, history, checks, panel, audit,
        historyPath: '/api/v2/' + historyPath, reason }
}

async function toggle(page, role, expectedStatus = 200) {
    const box = page.locator('#active-role-' + role)
    const roles = page.getByRole('button', { name: /Roles/ })
    if (!await box.isVisible()) await roles.click()
    const changed = page.waitForResponse(r => r.request().method() === 'PUT' && r.url().endsWith('/active-roles'))
    await box.press('Space')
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
    const pattern = '**' + historyPath + '?*'
    const ready = Promise.withResolvers()
    const release = Promise.withResolvers()
    await page.route(pattern, async route => {
        const response = await route.fetch()
        ready.resolve(response)
        await release.promise
        await route.fulfill({ response })
    }, { times: 1 })
    const request = page.waitForRequest(pattern)
    await button(page, 'Score history').click()
    await request
    const held = await ready.promise
    expect(held.status()).toBe(200)
    expect(await held.text()).toContain(reason)
    await toggle(page, history)
    expect((await page.request.get(historyPath)).status()).toBe(403)
    await expect(heading(page, 'Score history')).toHaveCount(0)
    const delivered = page.waitForResponse(pattern)
    release.resolve()
    await (await delivered).finished()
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

const browser = await chromium.launch()
try {
    const admin = await login(browser, 'admin', adminPassword)
    // The Users page explicitly refreshes the profile and permissions after it mounts.
    await admin.goto('/admin/users/user', { waitUntil: 'networkidle' })
    await expect(heading(admin, 'Users')).toBeVisible()
    const fixture = await setup(admin)
    await admin.context().close()
    const page = await login(browser, fixture.username, fixture.password)
    await testRoutes(page, fixture)
    await testDashboard(page, fixture)
} finally {
    await browser.close()
}
