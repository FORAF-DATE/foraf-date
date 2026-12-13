import { _electron, expect, test, type ElectronApplication, type Page } from '@playwright/test'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import * as path from 'node:path'

// The services the build points to; the test also calls them directly to prepare its own data.
const AUTH_URL = process.env.E2E_AUTH_URL ?? 'http://localhost:8080/api/auth'
const CATALOG_URL = process.env.E2E_CATALOG_URL ?? 'http://localhost:8083/api/v1'
// Fixed id of the GENERAL specialty, seeded by MS-Service-Catalog.
const GENERAL_SPECIALTY_ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e01'

function account(role: 'ADMIN' | 'OPHTHALMOLOGIST', defaultUsername: string) {
  const password = process.env[`AUTH_SEED_${role}_PASSWORD`]
  if (!password) throw new Error(`Set AUTH_SEED_${role}_PASSWORD to the password MS-Auth seeded`)
  return { username: process.env[`AUTH_SEED_${role}_USERNAME`] || defaultUsername, password }
}

const admin = () => account('ADMIN', 'admin.test')
const ophthalmologist = () => account('OPHTHALMOLOGIST', 'ophthalmologist.test')

const run = Date.now()
const reason = { code: `E2E-${run}`, name: `E2E motivo ${run}` }
let adminCookie = ''
let originalPrice = 0

async function api(url: string, method: string, body?: unknown) {
  const response = await fetch(url, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1', Cookie: adminCookie },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) throw new Error(`${method} ${url} answered ${response.status}`)
  return response
}

test.beforeAll(async () => {
  const login = await api(`${AUTH_URL}/staff/login`, 'POST', admin())
  adminCookie = login.headers.getSetCookie()[0].split(';')[0]
  originalPrice = ((await (await api(`${CATALOG_URL}/catalog/price`, 'GET')).json()) as { price: number }).price
  // The Desktop cannot create consultation reasons, so the test brings its own.
  await api(`${CATALOG_URL}/services`, 'POST', {
    specialtyId: GENERAL_SPECIALTY_ID, ...reason, durationMinutes: 30, requiresPreparation: false,
  })
})

test.afterAll(async () => {
  if (adminCookie) await api(`${CATALOG_URL}/catalog/price`, 'PUT', { price: originalPrice })
})

let app: ElectronApplication
let page: Page
let profile: string

// Every test gets its own profile directory, so no session survives from one to the next.
test.beforeEach(async () => {
  profile = await mkdtemp(path.join(tmpdir(), 'foraf-desktop-e2e-'))
  app = await _electron.launch({
    executablePath: require('electron') as unknown as string,
    // GitHub's Linux runners do not allow Chromium's sandbox.
    args: [path.resolve(__dirname, '..'), `--user-data-dir=${profile}`, ...(process.env.CI ? ['--no-sandbox'] : [])],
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

const section = (name: string) => page.getByRole('navigation', { name: 'Navegación principal' }).getByRole('link', { name })

test('the administrator manages the catalog and the price, and sees the specialists', async () => {
  await signIn(admin())

  await section('Motivos de consulta').click()
  await page.getByLabel('Buscar').fill(reason.code)
  for (const [action, notice] of [['Desactivar', 'Desactivado correctamente.'], ['Activar', 'Activado correctamente.']]) {
    await page.getByRole('button', { name: `${action} ${reason.name}` }).click()
    await page.getByRole('dialog').getByRole('button', { name: action, exact: true }).click()
    await expect(page.getByText(notice)).toBeVisible()
  }

  await section('Precio de la consulta').click()
  await page.getByLabel('Nuevo precio (USD)').fill('37.50')
  await page.getByRole('button', { name: 'Guardar precio' }).click()
  await expect(page.getByText('Precio actualizado correctamente.')).toBeVisible()
  await expect(page.getByTestId('current-price')).toContainText(/37[.,]50/)

  await section('Especialistas').click()
  await expect(page.getByRole('heading', { name: 'Especialistas', level: 1 })).toBeVisible()
  // The list comes from MS-MedicalProfessionals: a table or the empty state means it accepted the session.
  await expect(page.locator('.data-table, .empty-state')).toBeVisible()

  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  await expect(page.getByRole('heading', { name: 'Acceso del personal' })).toBeVisible()
})

test('an ophthalmologist only gets their own sections, and the bridge refuses other calls', async () => {
  await signIn(ophthalmologist())

  await expect(section('Perfil')).toBeVisible()
  await expect(section('Motivos de consulta')).toHaveCount(0)
  await expect(section('Especialistas')).toHaveCount(0)

  const refused = await page.evaluate(async () => {
    const bridge = (window as unknown as { staffApi: { request: (request: unknown) => Promise<unknown> } }).staffApi
    return bridge.request({ service: 'catalog', method: 'DELETE', path: 'services' }).then(() => '', (error: Error) => error.message)
  })
  expect(refused).toContain('Unsupported staff API request')
})
