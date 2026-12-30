import { _electron, expect, test, type ElectronApplication, type Page } from '@playwright/test'
import { mkdtemp, rm } from 'node:fs/promises'
import { randomUUID } from 'node:crypto'
import { tmpdir } from 'node:os'
import * as path from 'node:path'
import {
  clinicDate, daysFromToday, deactivate, generalService, newPatient, newSpecialist, staffAccount, staffCookie, freeSlots,
  type Service, type Specialist,
} from '../support/appointments'

const DESKTOP_APP_DIR = process.env.E2E_DESKTOP_APP_DIR || path.resolve(__dirname, '../../../clients/desktop')

// Needs MS-Payments running and APPT_PAYMENT_REQUIRED=true, as `E2E_PAYMENTS=true` says.
test.skip(process.env.E2E_PAYMENTS !== 'true', 'Payments are not switched on')

let admin = ''
let service: Service
let specialist: Specialist

test.beforeAll(async () => {
  admin = await staffCookie('ADMIN')
  service = await generalService(admin)
  specialist = await newSpecialist(admin, service.id)
})

test.afterAll(async () => {
  if (specialist) await deactivate(admin, specialist.id)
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
})

test.afterEach(async () => {
  await app.close()
  await rm(profile, { recursive: true, force: true, maxRetries: 5 })
})

async function signIn(role: Parameters<typeof staffAccount>[0]) {
  const user = staffAccount(role)
  await page.getByLabel('Nombre de usuario').fill(user.username)
  await page.getByLabel('Contraseña').fill(user.password)
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible()
}

async function signOut() {
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  await expect(page.getByRole('heading', { name: 'Acceso del personal' })).toBeVisible()
}

const section = (name: string) =>
  page.getByRole('navigation', { name: 'Navegación principal' }).getByRole('link', { name, exact: true })

// FOR-355: cash at reception, the refund of a cancelled appointment and its delivery.
test('reception charges in cash and later hands the refund out', async () => {
  test.setTimeout(180000)
  const patient = await newPatient()
  await signIn('RECEPTIONIST')
  await section('Gestión de citas').click()
  await page.getByRole('button', { name: 'Nueva cita' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Paciente (nombre o cédula)').fill(patient.identificationNumber)
  await dialog.getByRole('button', { name: 'Buscar paciente' }).click()
  await dialog.getByLabel('Resultado').selectOption(patient.id)
  await dialog.getByLabel('Servicio').selectOption(service.id)
  await dialog.getByLabel('Especialista').selectOption(specialist.id)
  const day = daysFromToday(3)
  await dialog.getByLabel('Fecha').fill(day)
  await dialog.locator('.slot-list button').first().click()
  await dialog.getByRole('button', { name: 'Registrar cita' }).click()
  await expect(dialog.getByText(/^Total: /)).toBeVisible()
  await dialog.getByRole('button', { name: 'Confirmar cobro' }).click()
  await expect(page.getByText('Pago registrado. La cita está confirmada.')).toBeVisible()
  await page.getByLabel('Fecha').fill(day)
  const row = page.getByRole('row').filter({ hasText: patient.fullName })
  await expect(row).toContainText('Confirmada', { timeout: 30000 })

  await section('Caja').click()
  await page.getByLabel('Fecha').fill(clinicDate())
  await expect(row.filter({ hasText: 'Cobro' })).toContainText('En la clínica')
  await signOut()

  await signIn('ADMIN')
  await section('Reembolsos por autorizar').click()
  await expect(page.getByRole('heading', { name: 'Reembolsos por autorizar' })).toBeVisible()
  await section('Gestión de citas').click()
  await page.getByLabel('Fecha').fill(day)
  await page.getByRole('button', { name: `Cancelar: ${patient.fullName}` }).click()
  await page.getByRole('dialog').getByLabel('Motivo').fill('E2E reembolso')
  await page.getByRole('dialog').getByRole('button', { name: 'Guardar' }).click()
  await expect(page.getByText('Cita cancelada.')).toBeVisible()
  await signOut()

  await signIn('RECEPTIONIST')
  await section('Caja').click()
  await page.getByLabel('Cédula del paciente').fill(patient.identificationNumber)
  // The refund is opened when MS-Payments hears of the cancellation.
  const deliver = page.getByRole('button', { name: 'Confirmar entrega' })
  await expect(async () => {
    await page.getByRole('button', { name: 'Buscar reembolsos' }).click()
    await expect(deliver).toBeEnabled({ timeout: 3000 })
  }).toPass({ timeout: 60000 })
  await deliver.click()
  await expect(page.getByText('Reembolso entregado.')).toBeVisible()
  await expect(row.filter({ hasText: 'Reembolso' })).toBeVisible()
})

// FOR-355: administration books and charges too.
test('the administrator charges in cash', async () => {
  const patient = await newPatient()
  await signIn('ADMIN')
  await section('Gestión de citas').click()
  await page.getByRole('button', { name: 'Nueva cita' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Paciente (nombre o cédula)').fill(patient.identificationNumber)
  await dialog.getByRole('button', { name: 'Buscar paciente' }).click()
  await dialog.getByLabel('Resultado').selectOption(patient.id)
  await dialog.getByLabel('Servicio').selectOption(service.id)
  await dialog.getByLabel('Especialista').selectOption(specialist.id)
  await dialog.getByLabel('Fecha').fill(daysFromToday(3))
  await dialog.locator('.slot-list button').first().click()
  await dialog.getByRole('button', { name: 'Registrar cita' }).click()
  await dialog.getByRole('button', { name: 'Confirmar cobro' }).click()
  await expect(page.getByText('Pago registrado. La cita está confirmada.')).toBeVisible()
})

// FOR-355: the cash desk follows what happens on another computer.
test('an open cash desk shows a charge made elsewhere by itself', async () => {
  const patient = await newPatient()
  await signIn('RECEPTIONIST')
  await section('Caja').click()
  await page.getByLabel('Fecha').fill(clinicDate())
  await expect(page.getByRole('heading', { name: 'Caja' })).toBeVisible()
  const row = page.getByRole('row').filter({ hasText: patient.fullName })
  await expect(row).toHaveCount(0)

  const reception = await staffCookie('RECEPTIONIST')
  const [slot] = await freeSlots(reception, specialist.id, service.id, daysFromToday(5), daysFromToday(9))
  const headers = { 'Content-Type': 'application/json', 'X-Session-Request': '1', Cookie: reception }
  const hold = await (await fetch('http://localhost:8084/api/v1/appointments/holds', { method: 'POST',
    headers: { ...headers, 'Idempotency-Key': randomUUID() },
    body: JSON.stringify({ patientId: patient.id, specialistId: specialist.id, serviceId: service.id, startAt: slot.start }),
  })).json()
  const paid = await fetch('http://localhost:8085/api/v1/payments/counter', { method: 'POST',
    headers: { ...headers, 'Idempotency-Key': randomUUID() }, body: JSON.stringify({ appointmentId: hold.id }) })
  expect(paid.status).toBe(201)

  await expect(row).toContainText('En la clínica', { timeout: 30000 })
})
