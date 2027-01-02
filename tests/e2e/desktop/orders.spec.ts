import { _electron, expect, test, type ElectronApplication, type Page } from '@playwright/test'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import * as path from 'node:path'
import {
  canCheckInNow, clinicDate, generalService, newPatient, ownSpecialist, readRules, saveRules, staffAccount, staffCookie, type Service, type Specialist,
} from '../support/appointments'
import { patientOrders, uploadResult } from '../support/orders'
import { completeConsultation, startedConsultation } from '../support/records'

const OUTSIDE_HOURS = 'Check-in only works around the clinic hours of a weekday'
const DESKTOP_APP_DIR = process.env.E2E_DESKTOP_APP_DIR || path.resolve(__dirname, '../../../clients/desktop')

let admin = ''
let reception = ''
let service: Service
let ophthalmologist: Specialist

test.beforeAll(async () => {
  admin = await staffCookie('ADMIN')
  reception = await staffCookie('RECEPTIONIST')
  service = await generalService(admin)
  ophthalmologist = await ownSpecialist(admin, service.id)
})

let app: ElectronApplication
let page: Page
let profile: string

test.beforeEach(async () => {
  profile = await mkdtemp(path.join(tmpdir(), 'foraf-desktop-e2e-'))
  app = await _electron.launch({
    executablePath: require('electron') as unknown as string,
    args: [DESKTOP_APP_DIR, `--user-data-dir=${profile}`, ...(process.env.CI ? ['--no-sandbox'] : [])],
    env: { ...(process.env as Record<string, string>), NODE_ENV: 'production' },
  })
  page = await app.firstWindow()
  const user = staffAccount('OPHTHALMOLOGIST_2')
  await page.getByLabel('Nombre de usuario').fill(user.username)
  await page.getByLabel('Contraseña').fill(user.password)
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await page.getByRole('navigation', { name: 'Navegación principal' })
    .getByRole('link', { name: 'Mi agenda', exact: true }).click()
})

test.afterEach(async () => {
  await app.close()
  await rm(profile, { recursive: true, force: true, maxRetries: 5 })
})

// FOR-400: the review queue opens from the menu.
test('the ophthalmologist opens the results waiting for review', async () => {
  await page.getByRole('link', { name: 'Órdenes por revisar' }).click()
  await expect(page.getByRole('heading', { name: 'Órdenes por revisar' })).toBeVisible()
  await expect(page.getByText('No se pudieron cargar las órdenes.')).toHaveCount(0)
})

// FOR-400: the main journey.
test('the ophthalmologist issues an order and reviews the result the patient sends', async () => {
  test.skip(!(await canCheckInNow()), OUTSIDE_HOURS)
  const rules = await readRules(admin)
  await saveRules(admin, { ...rules, checkInOpensMinutes: 240 })
  try {
    const patient = await newPatient()
    const appointment = await startedConsultation(reception, patient.id, ophthalmologist.id, service.id)
    // Late at night the next free time belongs to the following day.
    await page.getByLabel('Fecha').fill(clinicDate(Date.now() + 45 * 60_000))
    await page.getByRole('button', { name: `Registrar consulta: ${patient.fullName}` }).click()

    await page.getByRole('button', { name: 'Emitir orden' }).click()
    await expect(page.getByText('Elija el examen y escriba las indicaciones.')).toBeVisible()
    await page.getByLabel('Examen', { exact: true }).selectOption('VISUAL_FIELD')
    await page.getByLabel('Indicaciones de la orden').fill('Campo visual de ambos ojos')
    await page.getByRole('button', { name: 'Emitir orden' }).click()
    await expect(page.getByText('Orden emitida.')).toBeVisible()
    await expect(page.getByText('Esperando resultados')).toBeVisible()

    const [order] = await patientOrders(patient.cookie)
    await uploadResult(patient.cookie, order.id)
    await page.getByRole('link', { name: 'Órdenes por revisar' }).click()
    const card = page.getByRole('article').filter({ hasText: patient.fullName })
    await expect(card.getByText('resultado.pdf')).toBeVisible()
    await card.getByRole('button', { name: 'Marcar como revisada' }).click()
    await expect(card).toHaveCount(0)
    await completeConsultation(appointment)
  } finally {
    await saveRules(admin, rules)
  }
})
