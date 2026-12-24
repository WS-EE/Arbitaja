// Compare the admin guide with the direct grants in a freshly migrated local stack.
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import test from 'node:test'

test('the permission table matches the default roles, operations and scopes', async () => {
    const { ARBITAJA_TEST_URL: url, ARBITAJA_TEST_ADMIN_PASSWORD: password } = process.env
    assert.match(url, /^http:\/\/(localhost|127\.0\.0\.1):\d+$/)
    assert.ok(password, 'Set ARBITAJA_TEST_ADMIN_PASSWORD for the disposable stack')
    const login = await fetch(url + '/api/login-user', {
        method: 'POST', body: new URLSearchParams({ username: 'admin', password }), redirect: 'error'
    })
    assert.equal(login.status, 200)
    const cookie = login.headers.getSetCookie().find(c => c.startsWith('JSESSIONID=')).split(';')[0]
    async function get(path) {
        const response = await fetch(url + '/api/v2/' + path, { headers: { cookie }, redirect: 'error' })
        assert.equal(response.status, 200, path)
        return response.json()
    }

    const defaults = ['admin', 'user', 'scorer', 'judge', 'organiser']
    const roles = (await get('roles?size=100')).content.filter(role => defaults.includes(role.name))
    assert.equal(roles.length, defaults.length)
    const permissions = await get('permissions')
    const guide = await readFile(new URL('../../../docs/admin/users-roles-permissions.md', import.meta.url), 'utf8')
    const table = guide.split('## Permission keys\n')[1].split('\n### ')[0]
    const rows = table.split('\n').filter(line => line.startsWith('| `'))
    assert.equal(rows.length, permissions.length)
    for (const { key, operation, object_type, scopable } of permissions) {
        const row = rows.find(line => line.startsWith('| `' + key + '` |'))
        assert.ok(row, 'Missing permission ' + key)
        const [, , action, , scope, grants] = row.split('|').map(cell => cell.trim())
        assert.equal(action, operation + ' `' + object_type + '`', key)
        assert.equal(scope, scopable ? 'yes' : 'no', key)
        const direct = roles.filter(role => role.permissions.includes(key)).map(role => role.name)
        assert.deepEqual(grants.split(', ').sort(), direct.sort(), key)
    }
})
