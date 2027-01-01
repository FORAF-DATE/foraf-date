import { expect, test, type Page } from '@playwright/test'
import {
  book, canCheckInNow, daysFromToday, deactivate, generalService, newPatient, newSpecialist, PATIENT_PASSWORD, staffCookie, APPT_URL,
  type Patient, type Service, type Specialist,
} from '../support/appointments'

const OUTSIDE_HOURS = 'Check-in only works around the clinic hours of a weekday'

let admin = ''
let reception = ''
let service: Service
let specialist: Specialist

test.beforeAll(async () => {
  admin = await staffCookie('ADMIN')
  reception = await staffCookie('RECEPTIONIST')
  service = await generalService(admin)
  specialist = await newSpecialist(admin, service.id)
})

test.afterAll(async () => {
  if (specialist) await deactivate(admin, specialist.id)
})

async function signIn(page: Page, patient: Patient) {
  await page.goto('/iniciar-sesion')
  await page.getByLabel('Nombre de usuario').fill(patient.username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PATIENT_PASSWORD)
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page).toHaveURL(/\/bienvenida/)
}

async function openAppointment(page: Page) {
  await page.goto('/bienvenida/mis-citas')
  await page.getByRole('button', { name: new RegExp(specialist.fullName) }).click()
}

// FOR-259 and FOR-261: the main journey.
test('un paciente reserva una cita y la ve en «Mis citas» con su código', async ({ page }) => {
  await signIn(page, await newPatient())
  await page.goto('/bienvenida/reservar')
  await page.getByRole('button', { name: new RegExp(service.name) }).click()
  await page.getByRole('button', { name: specialist.fullName }).click()
  await page.getByLabel('Desde').fill(daysFromToday(3))
  await page.locator('.booking-time').first().click()
  await page.getByRole('button', { name: 'Confirmar cita' }).click()
  await expect(page.getByText('Tu cita quedó confirmada.')).toBeVisible()

  await openAppointment(page)
  await expect(page.getByText('Estado: Confirmada')).toBeVisible()
  await expect(page.getByText('Muestra este código al llegar.')).toBeVisible()
})

// FOR-259: denied case.
test('sin perfil de paciente no se puede reservar', async ({ page }) => {
  await signIn(page, await newPatient(false))
  await page.goto('/bienvenida/reservar')
  await expect(page.getByText('Completa tu perfil para poder reservar.')).toBeVisible()
  await expect(page.getByRole('button', { name: new RegExp(service.name) })).toHaveCount(0)
})

// FOR-260: the main journey.
test('un paciente reprograma y cancela su cita', async ({ page }) => {
  const patient = await newPatient()
  await book(patient.cookie, patient.id, specialist.id, service.id, 3)
  await signIn(page, patient)

  await openAppointment(page)
  await page.getByRole('button', { name: 'Reprogramar' }).click()
  await page.getByRole('button', { name: 'Confirmar nuevo horario' }).click()
  await expect(page.getByText('Selecciona el nuevo horario.')).toBeVisible()
  await page.getByLabel('Desde').fill(daysFromToday(5))
  await page.locator('.booking-time').first().click()
  await page.getByRole('button', { name: 'Confirmar nuevo horario' }).click()
  await expect(page.getByText('Tu cita fue reprogramada.')).toBeVisible()

  await page.getByRole('button', { name: 'Cancelar cita' }).click()
  await page.getByRole('button', { name: 'Sí, cancelar' }).click()
  await expect(page.getByText('Tu cita fue cancelada.')).toBeVisible()
  await expect(page.getByText('Estado: Cancelada')).toBeVisible()
})

// FOR-358: whoever arrived and was not seen may give the appointment up.
test('un paciente no atendido cancela su cita', async ({ page, request }) => {
  test.skip(!(await canCheckInNow()), OUTSIDE_HOURS)
  const patient = await newPatient()
  const { id } = await book(reception, patient.id, specialist.id, service.id)
  const headers = { Cookie: reception, 'X-Session-Request': '1' }
  expect((await request.post(`${APPT_URL}/${id}/check-in`, { headers })).status()).toBe(200)
  expect((await request.post(`${APPT_URL}/${id}/not-attended`, { headers, data: { reason: 'E2E' } })).status())
    .toBe(200)
  await signIn(page, patient)

  await openAppointment(page)
  await page.getByRole('button', { name: 'Cancelar cita' }).click()
  await page.getByRole('button', { name: 'Sí, cancelar' }).click()

  await expect(page.getByText('Estado: Cancelada')).toBeVisible()
})

// FOR-260: denied case.
test('pasado el plazo el paciente ya no puede cancelar', async ({ page }) => {
  const patient = await newPatient()
  // Reception can book a time that is only hours away, which is past the 24 hour deadline.
  const { start } = await book(reception, patient.id, specialist.id, service.id)
  test.skip(Date.parse(start) - Date.now() >= 24 * 3_600_000, 'No clinic time is left inside the deadline')
  await signIn(page, patient)

  await openAppointment(page)
  await page.getByRole('button', { name: 'Cancelar cita' }).click()
  await expect(page.getByText(/el plazo vence 24 horas antes de la cita/)).toBeVisible()
  await expect(page.getByRole('button', { name: 'Sí, cancelar' })).toHaveCount(0)
})

// FOR-261: denied case.
test('otro paciente no ve citas ajenas', async ({ page }) => {
  const owner = await newPatient()
  await book(owner.cookie, owner.id, specialist.id, service.id, 3)
  await signIn(page, await newPatient())

  await page.goto('/bienvenida/mis-citas')
  await expect(page.getByText('Todavía no tienes citas.')).toBeVisible()
})
