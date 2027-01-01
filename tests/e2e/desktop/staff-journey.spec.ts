import { _electron, expect, test, type ElectronApplication, type Page } from '@playwright/test'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import * as path from 'node:path'

// The services the build points to; the test also calls them directly to prepare its own data.
const AUTH_URL = process.env.E2E_AUTH_URL || 'http://localhost:8080/api/auth'
const CATALOG_URL = process.env.E2E_CATALOG_URL || 'http://localhost:8083/api/v1'
const MEDP_URL = process.env.E2E_MEDP_URL || 'http://localhost:8082/api/v1/medical-professionals'
// The built Desktop app (`clients/desktop`), which Electron starts.
const DESKTOP_APP_DIR = process.env.E2E_DESKTOP_APP_DIR || path.resolve(__dirname, '../../../clients/desktop')
// Fixed id of the GENERAL specialty, seeded by MS-Service-Catalog.
const GENERAL_SPECIALTY_ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e01'

function account(role: 'ADMIN' | 'RECEPTIONIST' | 'OPHTHALMOLOGIST', defaultUsername: string) {
  const password = process.env[`AUTH_SEED_${role}_PASSWORD`]
  if (!password) throw new Error(`Set AUTH_SEED_${role}_PASSWORD to the password MS-Auth seeded`)
  return { username: process.env[`AUTH_SEED_${role}_USERNAME`] || defaultUsername, password }
}

const admin = () => account('ADMIN', 'admin.test')
const ophthalmologist = () => account('OPHTHALMOLOGIST', 'ophthalmologist.test')
const receptionist = () => account('RECEPTIONIST', 'receptionist.test')

const run = Date.now()
let reason = { code: '', name: '' }
let adminCookie = ''
let originalPrice = 0
let serviceId = ''

async function api(url: string, method: string, body?: unknown, cookie = adminCookie) {
  const response = await fetch(url, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1', Cookie: cookie },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) throw new Error(`${method} ${url} answered ${response.status}`)
  return response
}

async function cookieOf(user: { username: string; password: string }) {
  const login = await api(`${AUTH_URL}/staff/login`, 'POST', user)
  return login.headers.getSetCookie()[0].split(';')[0]
}

test.beforeAll(async () => {
  adminCookie = await cookieOf(admin())
  originalPrice = ((await (await api(`${CATALOG_URL}/catalog/price`, 'GET')).json()) as { price: number }).price
  // The catalog has no endpoint to create services: the test uses an active seeded service of the general specialty.
  const listed = (await (await api(`${CATALOG_URL}/services`, 'GET')).json()) as
    { id: string; code: string; name: string; active: boolean; specialtyId: string }[]
  const seeded = listed.find((service) => service.active && service.specialtyId === GENERAL_SPECIALTY_ID)
  if (!seeded) throw new Error('No active seeded service of the general specialty')
  serviceId = seeded.id
  reason = { code: seeded.code, name: seeded.name }
})

const setServiceActive = (active: boolean) => api(`${CATALOG_URL}/services/${serviceId}/status`, 'PATCH', { active })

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

test('the administrator manages the catalog and the price, and sees the specialists', async () => {
  await signIn(admin())

  await section('Servicios').click()
  await page.getByLabel('Buscar').fill(reason.code)
  for (const [action, notice] of [['Desactivar', 'Desactivado correctamente.'], ['Activar', 'Activado correctamente.']]) {
    await page.getByRole('button', { name: `${action} ${reason.name}` }).click()
    await page.getByRole('dialog').getByRole('button', { name: action, exact: true }).click()
    await expect(page.getByText(notice)).toBeVisible()
  }

  await section('Precio de los servicios').click()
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
  await expect(section('Servicios')).toHaveCount(0)
  await expect(section('Especialistas')).toHaveCount(0)

  const refused = await page.evaluate(async () => {
    const bridge = (window as unknown as { staffApi: { request: (request: unknown) => Promise<unknown> } }).staffApi
    return bridge.request({ service: 'catalog', method: 'DELETE', path: 'services' }).then(() => '', (error: Error) => error.message)
  })
  expect(refused).toContain('Unsupported staff API request')
})

test('an ophthalmologist keeps their profile, weekly schedule and blocks, and sees changes live', async () => {
  await signIn(ophthalmologist())
  await section('Perfil').click()

  // A fresh environment has no profile yet; a repeated local run edits the one it already has.
  const register = page.getByRole('button', { name: 'Guardar perfil' })
  const edit = page.getByRole('button', { name: 'Editar perfil' })
  await expect(register.or(edit)).toBeVisible()
  if (await edit.isVisible()) {
    await edit.click()
    await page.getByRole('button', { name: 'Guardar cambios' }).click()
  } else {
    await register.click()
    await expect(page.getByText('Ingresa tu nombre completo.')).toBeVisible()
    await page.getByLabel('Nombre completo').fill('E2E Oftalmólogo')
    await page.getByLabel('Número de licencia profesional').fill(`E2E-${run}`)
    await page.getByRole('checkbox').first().check()
    await register.click()
  }
  await expect(page.getByText('Perfil guardado correctamente.')).toBeVisible()

  await page.getByRole('button', { name: 'Editar horario' }).click()
  await page.getByRole('checkbox', { name: /^Lunes/ }).check()
  await page.getByRole('button', { name: 'Guardar horario' }).click()
  await expect(page.getByText('Horario guardado correctamente.')).toBeVisible()

  const blockReason = `E2E bloqueo ${run}`
  await page.getByRole('button', { name: 'Nuevo bloqueo' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Tipo').selectOption('ABSENCE')
  await dialog.getByLabel('Desde').fill('2030-01-07')
  // The hours offered depend on the service durations; the last one before closing is always among them.
  const startTime = dialog.getByLabel('Hora de inicio')
  await startTime.selectOption(await startTime.locator('option').nth(-2).getAttribute('value'))
  await dialog.getByLabel('Hasta').fill('2030-01-07')
  // The last end offered is the clinic's closing time.
  const endTime = dialog.getByLabel('Hora de fin')
  await endTime.selectOption(await endTime.locator('option').last().getAttribute('value'))
  await dialog.getByLabel('Motivo (opcional)').fill(blockReason)
  await dialog.getByRole('button', { name: 'Crear bloqueo' }).click()
  await expect(page.getByText('Bloqueo creado correctamente.')).toBeVisible()
  const block = page.getByRole('row').filter({ hasText: blockReason })
  await block.getByRole('button', { name: /Liberar bloqueo/ }).click()
  await dialog.getByRole('button', { name: 'Liberar', exact: true }).click()
  await expect(page.getByText('Bloqueo liberado correctamente.')).toBeVisible()
  await expect(block).toHaveCount(0)

  // Administration deactivates and reactivates the profile elsewhere: the open screen follows without reloading.
  const own = (await (await api(`${MEDP_URL}/specialists/me`, 'GET', undefined,
    await cookieOf(ophthalmologist()))).json()) as { id: string }
  const inactive = page.getByText('Tu perfil está desactivado')
  const editActions = ['Editar perfil', 'Editar horario', 'Nuevo bloqueo']
  await api(`${MEDP_URL}/specialists/${own.id}/status`, 'PATCH', { status: 'INACTIVE' })
  await expect(inactive).toBeVisible()
  for (const name of editActions) await expect(page.getByRole('button', { name })).toHaveCount(0)
  // The service refuses the changes too, and the ophthalmologist can still read.
  const ownCookie = await cookieOf(ophthalmologist())
  await expect(api(`${MEDP_URL}/specialists/${own.id}/schedules`, 'PUT', { schedules: [] }, ownCookie))
    .rejects.toThrow('answered 403')
  await api(`${MEDP_URL}/specialists/${own.id}/schedules`, 'GET', undefined, ownCookie)
  await api(`${MEDP_URL}/specialists/${own.id}/status`, 'PATCH', { status: 'ACTIVE' })
  await expect(inactive).toHaveCount(0)
  for (const name of editActions) await expect(page.getByRole('button', { name })).toBeVisible()
})

test('an ophthalmologist chooses which services they attend', async () => {
  const cookie = await cookieOf(ophthalmologist())
  const original = (await (await api(`${MEDP_URL}/specialists/me`, 'GET', undefined, cookie)).json()) as {
    id: string; fullName: string; professionalLicenseNumber: string; contactEmail: string | null
    specialties: Array<{ id: string }>; services: Array<{ id: string }>
  }
  await signIn(ophthalmologist())
  await section('Perfil').click()
  const services = page.getByRole('region', { name: 'Servicios' })
  const save = async () => {
    await page.getByRole('button', { name: 'Guardar cambios' }).click()
    await expect(page.getByText('Perfil guardado correctamente.')).toBeVisible()
  }

  try {
    await page.getByRole('button', { name: 'Editar perfil' }).click()
    await expect(services.getByText('Si no marcas ninguno, atenderás todos los servicios')).toBeVisible()
    await page.getByLabel('Oftalmología general').check()
    for (const box of await services.getByRole('checkbox').all()) await box.uncheck()
    await services.getByLabel(reason.name).check()

    // Administration withdraws the service elsewhere: the open form follows, says so, and follows its return.
    await setServiceActive(false)
    await expect(services.getByLabel(reason.name)).toHaveCount(0)
    await expect(services.getByText('Un servicio que marcaste no está disponible temporalmente.')).toBeVisible()
    await setServiceActive(true)
    await expect(services.getByLabel(reason.name)).toBeChecked()
    await save()
    await expect(services.getByRole('listitem')).toHaveText([new RegExp(reason.name)])
    // The saved view follows too.
    await setServiceActive(false)
    await expect(services.getByText('Los servicios que marcaste no están disponibles temporalmente.')).toBeVisible()
    await setServiceActive(true)
    await expect(services.getByRole('listitem')).toHaveText([new RegExp(reason.name)])

    await page.getByRole('button', { name: 'Editar perfil' }).click()
    await services.getByLabel(reason.name).uncheck()
    await save()
    await expect(services.getByRole('listitem').filter({ hasText: reason.name })).toBeVisible()
    expect(await services.getByRole('listitem').count()).toBeGreaterThan(1)
  } finally {
    await api(`${MEDP_URL}/specialists/${original.id}`, 'PUT', {
      fullName: original.fullName,
      professionalLicenseNumber: original.professionalLicenseNumber,
      contactEmail: original.contactEmail,
      specialtyIds: original.specialties.map((specialty) => specialty.id),
      serviceIds: original.services.map((service) => service.id),
    }, cookie)
  }
})

test('an open price screen follows a change made on another computer', async () => {
  await signIn(receptionist())
  await section('Precio de los servicios').click()
  await expect(page.getByTestId('current-price')).toBeVisible()

  await api(`${CATALOG_URL}/catalog/price`, 'PUT', { price: 41.25 })

  await expect(page.getByTestId('current-price')).toContainText(/41[.,]25/)
})

test('the administrator deactivates and activates a specialist', async () => {
  const own = (await (await api(`${MEDP_URL}/specialists/me`, 'GET', undefined,
    await cookieOf(ophthalmologist()))).json()) as { fullName: string }

  await signIn(admin())
  await section('Especialistas').click()
  await page.getByLabel('Buscar').fill(own.fullName)
  for (const action of ['Desactivar', 'Activar']) {
    await page.getByRole('button', { name: `${action} ${own.fullName}` }).click()
    await page.getByRole('dialog').getByRole('button', { name: action, exact: true }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
  }
  await expect(page.getByRole('button', { name: `Desactivar ${own.fullName}` })).toBeVisible()
})

test('an open service list follows a deactivation made on another computer', async () => {
  await signIn(receptionist())
  await section('Servicios').click()
  await page.getByLabel('Buscar').fill(reason.code)
  const row = page.getByRole('row').filter({ hasText: reason.name })
  await expect(row).toBeVisible()

  // Reception only sees active services: the row leaves and comes back.
  await setServiceActive(false)
  await expect(row).toHaveCount(0)
  await setServiceActive(true)
  await expect(row).toBeVisible()
})

test('reception reads the catalog and reaches the price, without the other sections', async () => {
  await signIn(receptionist())

  await expect(section('Especialistas')).toHaveCount(0)
  await expect(section('Perfil')).toHaveCount(0)
  await section('Servicios').click()
  await page.getByLabel('Buscar').fill(reason.code)
  await expect(page.getByText(reason.name)).toBeVisible()
  await expect(page.getByRole('button', { name: `Desactivar ${reason.name}` })).toHaveCount(0)

  await section('Precio de los servicios').click()
  await expect(page.getByTestId('current-price')).toBeVisible()
})
