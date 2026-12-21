import { _electron, expect, test, type ElectronApplication, type Page } from '@playwright/test'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import * as path from 'node:path'

const AUTH_URL = process.env.E2E_AUTH_URL || 'http://localhost:8080/api/auth'
const NOTICE_URL = process.env.E2E_AUTH_NOTICE_URL || 'http://localhost:8080/internal/directory-notices'
const NOTICE_SECRET = process.env.AUTH_INTERNAL_SHARED_SECRET
const DESKTOP_APP_DIR = process.env.E2E_DESKTOP_APP_DIR || path.resolve(__dirname, '../../../clients/desktop')

type Role = 'ADMIN' | 'RECEPTIONIST' | 'OPHTHALMOLOGIST'

function account(role: Role, defaultUsername: string) {
  const password = process.env[`AUTH_SEED_${role}_PASSWORD`]
  if (!password) throw new Error(`Set AUTH_SEED_${role}_PASSWORD to the password MS-Auth seeded`)
  return { username: process.env[`AUTH_SEED_${role}_USERNAME`] || defaultUsername, password }
}

const admin = () => account('ADMIN', 'admin.test')
const receptionist = () => account('RECEPTIONIST', 'receptionist.test')

async function api(url: string, body: unknown, cookie = '') {
  const response = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1', Cookie: cookie },
    body: JSON.stringify(body),
  })
  if (!response.ok) throw new Error(`POST ${url} answered ${response.status}`)
  return response
}

async function adminCookie() {
  const login = await api(`${AUTH_URL}/staff/login`, admin())
  return login.headers.getSetCookie()[0].split(';')[0]
}

const setEnabled = async (username: string, enabled: boolean) =>
  api(`${AUTH_URL}/staff/accounts/${username}/${enabled ? 'enable' : 'disable'}`, { password: admin().password }, await adminCookie())

let app: ElectronApplication
let page: Page
let profile: string

// Every test gets its own profile directory, so no session survives from one to the next.
test.beforeEach(async () => {
  profile = await mkdtemp(path.join(tmpdir(), 'foraf-desktop-e2e-'))
  app = await _electron.launch({
    executablePath: require('electron') as unknown as string,
    args: [DESKTOP_APP_DIR, `--user-data-dir=${profile}`, ...(process.env.CI ? ['--no-sandbox'] : [])],
    env: { ...(process.env as Record<string, string>), NODE_ENV: 'production' },
  })
  page = await app.firstWindow()
})

test.afterEach(async () => {
  await app.close()
  await rm(profile, { recursive: true, force: true, maxRetries: 5 })
})

async function signIn(user: { username: string; password: string }) {
  await page.getByLabel('Nombre de usuario').fill(user.username)
  await page.getByLabel('Contraseña').fill(user.password)
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible()
}

const section = (name: string) => page.getByRole('navigation', { name: 'Navegación principal' }).getByRole('link', { name, exact: true })

test('the sign-in asks for both fields and refuses wrong credentials with a clear message', async () => {
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page.getByText('Ingresa tu usuario.')).toBeVisible()
  await expect(page.getByText('Ingresa tu contraseña.')).toBeVisible()

  await page.getByLabel('Nombre de usuario').fill(admin().username)
  await page.getByLabel('Contraseña').fill('not-the-password')
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page.getByText('El usuario o la contraseña no son correctos.')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toHaveCount(0)
})

test('the administrator needs their password to see the staff, and then sees every account', async () => {
  await signIn(admin())
  await section('Personal').click()
  await expect(page.getByRole('heading', { name: 'Personal' })).toBeVisible()

  await page.getByLabel('Tu contraseña').fill('not-the-password')
  await page.getByRole('button', { name: 'Ver personal' }).click()
  await expect(page.getByRole('alert')).toBeVisible()
  await expect(page.getByRole('table')).toHaveCount(0)

  await page.getByLabel('Tu contraseña').fill(admin().password)
  await page.getByRole('button', { name: 'Ver personal' }).click()
  const table = page.getByRole('table', { name: 'Personal' })
  await expect(table.getByText(receptionist().username, { exact: true }).first()).toBeVisible()
  await expect(table.getByText('Activa').first()).toBeVisible()
})

test('the receptionist is refused the Personal section even by going to its address', async () => {
  await signIn(receptionist())
  await expect(section('Personal')).toHaveCount(0)
  await page.evaluate(() => { window.location.hash = '#/personal' })
  await expect(page.getByLabel('Tu contraseña')).toHaveCount(0)
  await expect(page.getByText('No tienes acceso a esta sección. Solo está disponible para administración.')).toBeVisible()
})

test('an open session ends at once when the administrator disables the account, and it works again once enabled', async () => {
  await signIn(receptionist())
  try {
    await setEnabled(receptionist().username, false)
    await expect(page.getByText('Tu sesión se cerró porque tu acceso fue desactivado o venció.')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toHaveCount(0)

    await page.getByLabel('Nombre de usuario').fill(receptionist().username)
    await page.getByLabel('Contraseña').fill(receptionist().password)
    await page.getByRole('button', { name: 'Ingresar' }).click()
    await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toHaveCount(0)
  } finally {
    // Whatever happens, leave the account enabled for the other tests and the next run.
    await setEnabled(receptionist().username, true)
  }
  await signIn(receptionist())
})

test('an open session ends when the directory reports the account disabled, even if nobody used the application', async () => {
  test.skip(!NOTICE_SECRET, 'Set AUTH_INTERNAL_SHARED_SECRET to the secret MS-Auth was started with')
  await signIn(receptionist())

  // What the function that reads the directory log sends; the account itself stays enabled in the directory.
  const notice = await fetch(NOTICE_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Internal-Secret': NOTICE_SECRET as string },
    body: JSON.stringify({ event: 'ACCOUNT_DISABLED', account: receptionist().username }),
  })
  expect(notice.status).toBe(204)

  await expect(page.getByText('Tu sesión se cerró porque tu acceso fue desactivado o venció.')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toHaveCount(0)
})
