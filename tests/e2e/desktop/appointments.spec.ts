import { _electron, expect, test, type ElectronApplication, type Page } from '@playwright/test'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import * as path from 'node:path'
import {
  blockSchedule, book, canCheckInNow, clinicDate, clinicHours, daysFromToday, deactivate, generalService, newPatient,
  newSpecialist, ownSpecialist, readRules,
  saveRules, staffAccount, staffCookie, type Rules, type Service, type Specialist,
} from '../support/appointments'

const OUTSIDE_HOURS = 'Check-in only works around the clinic hours of a weekday'
const DESKTOP_APP_DIR = process.env.E2E_DESKTOP_APP_DIR || path.resolve(__dirname, '../../../clients/desktop')

let admin = ''
let reception = ''
let service: Service
let specialist: Specialist
let ophthalmologist: Specialist
let originalRules: Rules

test.beforeAll(async () => {
  admin = await staffCookie('ADMIN')
  reception = await staffCookie('RECEPTIONIST')
  service = await generalService(admin)
  specialist = await newSpecialist(admin, service.id)
  ophthalmologist = await ownSpecialist(admin, service.id)
  originalRules = await readRules(admin)
  // The widest check-in window, so that the next free time can always be checked in.
  await saveRules(admin, { ...originalRules, checkInOpensMinutes: 240 })
})

test.afterAll(async () => {
  if (originalRules) await saveRules(admin, originalRules)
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

// FOR-262: the main journey.
test('reception books a patient and checks them in', async () => {
  test.skip(process.env.E2E_PAYMENTS === 'true', 'With payments on, booking charges in cash: see payments.spec.ts')
  test.skip(!(await canCheckInNow()), OUTSIDE_HOURS)
  const patient = await newPatient()
  await signIn('RECEPTIONIST')
  await section('Gestión de citas').click()
  await page.getByRole('button', { name: 'Nueva cita' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByRole('button', { name: 'Registrar cita' }).click()
  await expect(dialog.getByText('Completa los campos obligatorios.')).toBeVisible()
  await dialog.getByLabel('Paciente (nombre o cédula)').fill(patient.identificationNumber)
  await dialog.getByRole('button', { name: 'Buscar paciente' }).click()
  await dialog.getByLabel('Resultado').selectOption(patient.id)
  await dialog.getByLabel('Servicio').selectOption(service.id)
  await dialog.getByLabel('Especialista').selectOption(specialist.id)
  // Late at night the next free time belongs to the following day.
  const day = clinicDate(Date.now() + 45 * 60_000)
  await dialog.getByLabel('Fecha').fill(day)
  await dialog.locator('.slot-list button').first().click()
  await dialog.getByRole('button', { name: 'Registrar cita' }).click()
  await expect(page.getByText('Cita registrada.')).toBeVisible()

  await page.getByLabel('Fecha').fill(day)
  await page.getByRole('button', { name: `Check-in: ${patient.fullName}` }).click()
  await expect(page.getByText('Check-in registrado.')).toBeVisible()
  await expect(page.getByRole('row').filter({ hasText: patient.fullName })).toContainText('En sala de espera')
})

// FOR-262 and FOR-263: the open board follows a booking made elsewhere, found by the patient's name.
test('a booking made elsewhere appears live and is found by name to check it in', async () => {
  test.skip(!(await canCheckInNow()), OUTSIDE_HOURS)
  const patient = await newPatient()
  await signIn('RECEPTIONIST')
  await section('Gestión de citas').click()
  const day = clinicDate(Date.now() + 45 * 60_000)
  await page.getByLabel('Fecha').fill(day)

  await book(reception, patient.id, specialist.id, service.id)
  const row = page.getByRole('row').filter({ hasText: patient.fullName })
  await expect(row).toContainText('Confirmada')

  await page.getByLabel('Buscar paciente por nombre').fill(patient.fullName.toUpperCase())
  await page.getByRole('button', { name: `Check-in: ${patient.fullName}` }).click()
  await expect(page.getByText('Check-in registrado.')).toBeVisible()
  await expect(row).toContainText('En sala de espera')

  // FOR-359: whoever goes away before being seen counts as absent.
  await page.getByRole('button', { name: `Se retiró: ${patient.fullName}` }).click()
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click()
  await expect(row).toContainText('No asistió')
})

// FOR-262: failure case.
test('reception is told when no appointment matches the name', async () => {
  const patient = await newPatient()
  await book(reception, patient.id, specialist.id, service.id, 3)
  await signIn('RECEPTIONIST')
  await section('Gestión de citas').click()
  await page.getByLabel('Fecha').fill(daysFromToday(3))
  await page.getByLabel('Buscar paciente por nombre').fill('nadie con este nombre')
  await expect(page.getByText('Ningún paciente coincide con la búsqueda.')).toBeVisible()
})

// FOR-260 and FOR-263: the administrator's exceptions, and the read only view of today.
test('the administrator cancels from the management section, and today is only to look at', async () => {
  const patient = await newPatient()
  await book(reception, patient.id, specialist.id, service.id, 3)
  await signIn('ADMIN')
  await section('Agenda del día').click()
  await expect(page.getByRole('heading', { name: 'Fila de espera' })).toBeVisible()
  await expect(page.getByLabel('Fecha')).toHaveCount(0)

  await section('Gestión de citas').click()
  await page.getByLabel('Fecha').fill(daysFromToday(3))
  await page.getByRole('button', { name: `Cancelar: ${patient.fullName}` }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Motivo').fill('E2E excepción')
  await dialog.getByRole('button', { name: 'Guardar' }).click()
  await expect(page.getByText('Cita cancelada.')).toBeVisible()
})

// FOR-263: the main journey.
test('the waiting queue and the specialist follow a patient through the consultation', async () => {
  test.skip(!(await canCheckInNow()), OUTSIDE_HOURS)
  const patient = await newPatient()
  const appointment = await book(reception, patient.id, ophthalmologist.id, service.id)
  const day = clinicDate(appointment.start)

  await signIn('RECEPTIONIST')
  await section('Gestión de citas').click()
  await page.getByLabel('Fecha').fill(day)
  await page.getByRole('button', { name: `Check-in: ${patient.fullName}` }).click()
  await expect(page.getByText('Check-in registrado.')).toBeVisible()
  await section('Agenda del día').click()
  await expect(page.getByRole('region', { name: 'Fila de espera' })).toContainText(patient.fullName)
  await signOut()

  await signIn('OPHTHALMOLOGIST_2')
  await section('Mi agenda').click()
  await page.getByLabel('Fecha').fill(day)
  await page.getByRole('button', { name: `Iniciar consulta: ${patient.fullName}` }).click()
  await expect(page.getByText('Consulta iniciada.')).toBeVisible()
  await page.getByRole('button', { name: `Finalizar consulta: ${patient.fullName}` }).click()
  await expect(page.getByText('Consulta finalizada.')).toBeVisible()
})

// FOR-263: empty day and denied sections.
test('an empty day says so, and a specialist gets no reception or rules', async () => {
  await signIn('OPHTHALMOLOGIST_2')
  await expect(section('Gestión de citas')).toHaveCount(0)
  await expect(section('Reglas de citas')).toHaveCount(0)
  await section('Mi agenda').click()
  await page.getByLabel('Fecha').fill('2020-01-01')
  await expect(page.getByText('No hay citas para esta fecha.')).toBeVisible()
})

// FOR-264: the main journey, with its invalid values.
test('the administrator changes the rules and solves a flagged appointment', async () => {
  const patient = await newPatient()
  const appointment = await book(reception, patient.id, specialist.id, service.id, 3)
  await blockSchedule(admin, specialist.id, appointment.start)

  await signIn('ADMIN')
  await section('Reglas de citas').click()
  const hold = page.getByLabel('Apartado temporal (minutos)')
  const original = await hold.inputValue()
  await hold.fill('0')
  await page.getByRole('button', { name: 'Guardar reglas' }).click()
  await expect(page.getByText('Ingresa un valor válido.')).toBeVisible()
  await hold.fill(original)
  await page.getByRole('button', { name: 'Guardar reglas' }).click()
  await expect(page.getByText('Reglas actualizadas.')).toBeVisible()

  await page.getByRole('button', { name: `Cancelar: ${patient.fullName}` }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByRole('button', { name: 'Guardar' }).click()
  await expect(dialog.getByText('Indica el motivo.')).toBeVisible()
  await dialog.getByLabel('Motivo').fill('E2E agenda bloqueada')
  await dialog.getByRole('button', { name: 'Guardar' }).click()
  await expect(page.getByText('Cita cancelada.')).toBeVisible()
})

// FOR-381: the clinic hours, restored at the end.
test('the administrator changes the clinic hours', async () => {
  await signIn('ADMIN')
  await section('Reglas de citas').click()
  const closing = page.getByLabel('Hora de cierre')
  const original = await closing.inputValue()
  const save = page.getByRole('button', { name: 'Guardar horario de atención' })
  await closing.fill('07:00')
  await save.click()
  await expect(page.getByText('La hora de apertura debe ser anterior a la de cierre.')).toBeVisible()
  await closing.fill('16:00')
  await save.click()
  await expect(page.getByText('Horario de atención actualizado.')).toBeVisible()
  expect((await clinicHours(admin)).closing).toBe('16:00')
  await closing.fill(original)
  await save.click()
  await expect.poll(async () => (await clinicHours(admin)).closing).toBe(original)
})

// FOR-264: denied case.
test('reception cannot reach the appointment rules', async () => {
  await signIn('RECEPTIONIST')
  await expect(section('Gestión de citas')).toBeVisible()
  await expect(section('Reglas de citas')).toHaveCount(0)
})
