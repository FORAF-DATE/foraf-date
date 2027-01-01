import { _electron, expect, test, type ElectronApplication, type Page } from '@playwright/test'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import * as path from 'node:path'
import {
  book, canCheckInNow, clinicDate, daysFromToday, generalService, newPatient, ownSpecialist, readRules, saveRules,
  staffAccount, staffCookie, type Service, type Specialist,
} from '../support/appointments'
import { startedConsultation } from '../support/records'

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

// FOR-368: the history of a patient who has not been attended.
test('the ophthalmologist opens the history from their agenda', async () => {
  const patient = await newPatient()
  await book(reception, patient.id, ophthalmologist.id, service.id, 3)
  await page.getByLabel('Fecha').fill(daysFromToday(3))
  await page.getByRole('button', { name: `Historia clínica: ${patient.fullName}` }).click()
  await expect(page.getByRole('heading', { name: 'Historia clínica' })).toBeVisible()
  await expect(page.getByText('Esta cita no tiene consulta registrada.')).toBeVisible()
})

// FOR-367: the main journey.
test('the ophthalmologist records, signs and complements a consultation', async () => {
  test.skip(!(await canCheckInNow()), OUTSIDE_HOURS)
  const rules = await readRules(admin)
  await saveRules(admin, { ...rules, checkInOpensMinutes: 240 })
  try {
    const patient = await newPatient()
    await startedConsultation(reception, patient.id, ophthalmologist.id, service.id)
    // Late at night the next free time belongs to the following day.
    await page.getByLabel('Fecha').fill(clinicDate(Date.now() + 45 * 60_000))
    await page.getByRole('button', { name: `Registrar consulta: ${patient.fullName}` }).click()

    await page.getByRole('button', { name: 'Firmar consulta' }).click()
    await expect(page.getByText('Complete el motivo y el diagnóstico para firmar.')).toBeVisible()
    await page.getByLabel('Motivo de consulta').fill('Ardor')
    await page.getByLabel('Diagnóstico').fill('Ojo seco')
    await page.getByRole('button', { name: 'Guardar borrador' }).click()
    await expect(page.getByText('Borrador guardado.')).toBeVisible()
    await page.getByRole('button', { name: 'Firmar consulta' }).click()
    await page.getByRole('dialog').getByRole('button', { name: 'Firmar', exact: true }).click()
    await expect(page.getByText('Consulta firmada.', { exact: true })).toBeVisible()

    await page.getByLabel('Nueva nota').fill('Volver en un mes')
    await page.getByRole('button', { name: 'Agregar nota' }).click()
    await expect(page.getByText('Nota agregada.')).toBeVisible()
  } finally {
    await saveRules(admin, rules)
  }
})
