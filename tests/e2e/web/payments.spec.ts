import { expect, test, type Page } from '@playwright/test'
import {
  daysFromToday, deactivate, generalService, newPatient, newSpecialist, PATIENT_PASSWORD, staffCookie,
  type Patient, type Service, type Specialist,
} from '../support/appointments'

// Needs payments on (APPT_PAYMENT_REQUIRED=true, PAY_GATEWAY=stripe, test keys and a price), so it is asked for.
test.skip(!process.env.E2E_PAYMENTS, 'Set E2E_PAYMENTS=true with Stripe test mode running')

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

async function holdSlot(page: Page, patient: Patient) {
  await page.goto('/iniciar-sesion')
  await page.getByLabel('Nombre de usuario').fill(patient.username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PATIENT_PASSWORD)
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page).toHaveURL(/\/bienvenida/)
  await page.goto('/bienvenida/reservar')
  await page.getByRole('button', { name: new RegExp(service.name) }).click()
  await page.getByRole('button', { name: specialist.fullName }).click()
  await page.getByLabel('Desde').fill(daysFromToday(3))
  // FOR-357: reloading stays on the same step, with what was chosen.
  await page.reload()
  await expect(page.getByLabel('Desde')).toHaveValue(daysFromToday(3))
  await page.locator('.booking-time').first().click()
}

async function payWith(page: Page, number: string) {
  const card = page.frameLocator('iframe[name^="__privateStripeFrame"]').first()
  await card.locator('input[name="cardnumber"]').fill(number)
  await card.locator('input[name="exp-date"]').fill('12 / 34')
  await card.locator('input[name="cvc"]').fill('123')
  await page.getByRole('button', { name: 'Pagar', exact: true }).click()
}

// FOR-353: the main journey, with a rejected card first.
test('un paciente paga su cita y queda confirmada', async ({ page }) => {
  await holdSlot(page, await newPatient())
  // The slot is paid on its appointment, in «Mis citas».
  await expect(page).toHaveURL(/\/bienvenida\/mis-citas/)
  await expect(page.getByText(/^Total: /)).toBeVisible()
  await page.reload()
  await expect(page.getByText(/^Total: /)).toBeVisible()

  await payWith(page, '4000 0000 0000 0002')
  await expect(page.getByText('Tu pago fue rechazado. Intenta con otra tarjeta.')).toBeVisible({ timeout: 30000 })

  await payWith(page, '4242 4242 4242 4242')
  await expect(page.getByText('Pago aprobado. Tu cita está confirmada.')).toBeVisible({ timeout: 40000 })
  await expect(page.getByText('Estado: Confirmada')).toBeVisible()
  await expect(page.getByText('Muestra este código al llegar.')).toBeVisible()
  await page.reload()
  await expect(page.getByText('Estado: Confirmada')).toBeVisible()
  await page.getByRole('button', { name: 'Volver' }).click()
  await page.reload()
  await expect(page.getByRole('heading', { name: 'Próximas' })).toBeVisible()
})

// FOR-353: giving the payment up frees the slot.
test('al cancelar el pago el horario queda libre', async ({ page }) => {
  await holdSlot(page, await newPatient())
  await page.getByRole('button', { name: 'Cancelar pago' }).click()
  await expect(page.getByText('Cancelaste el pago. El horario quedó libre.')).toBeVisible()
  await expect(page.locator('.booking-time').first()).toBeVisible()
  await page.goto('/bienvenida/mis-citas')
  await expect(page.getByText('Todavía no tienes citas.')).toBeVisible()
})
