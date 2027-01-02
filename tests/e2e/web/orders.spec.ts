import { expect, test, type Page } from '@playwright/test'
import {
  canCheckInNow, generalService, newPatient, ownSpecialist, PATIENT_PASSWORD, readRules, saveRules, staffCookie,
  type Patient,
} from '../support/appointments'
import { issueExam, patientOrders, resultFile, reviewOrder } from '../support/orders'
import { completeConsultation, startedConsultation } from '../support/records'

const OUTSIDE_HOURS = 'Check-in only works around the clinic hours of a weekday'

async function openOrders(page: Page, patient: Patient) {
  await page.goto('/iniciar-sesion')
  await page.getByLabel('Nombre de usuario').fill(patient.username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PATIENT_PASSWORD)
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page).toHaveURL(/\/bienvenida/)
  await page.getByRole('button', { name: 'Mis órdenes' }).click()
}

// FOR-400: empty case and the public check.
test('un paciente sin órdenes ve la lista vacía', async ({ page }) => {
  await openOrders(page, await newPatient())
  await expect(page.getByText('Aún no tiene órdenes de exámenes.')).toBeVisible()
})

test('un código desconocido no corresponde a ninguna orden', async ({ page }) => {
  await page.goto('/verify-order/desconocido')
  await expect(page.getByText('No encontramos esta orden.')).toBeVisible()
})

// FOR-400: main journey and real time.
test('el paciente recibe la orden, sube el resultado y ve la revisión sin recargar', async ({ page }) => {
  test.skip(!(await canCheckInNow()), OUTSIDE_HOURS)
  const admin = await staffCookie('ADMIN')
  const service = await generalService(admin)
  const specialist = await ownSpecialist(admin, service.id)
  const rules = await readRules(admin)
  await saveRules(admin, { ...rules, checkInOpensMinutes: 240 })
  try {
    const patient = await newPatient()
    const appointment = await startedConsultation(await staffCookie('RECEPTIONIST'), patient.id, specialist.id,
      service.id)
    await openOrders(page, patient)
    await expect(page.getByText('Aún no tiene órdenes de exámenes.')).toBeVisible()

    await issueExam(appointment, 'Campo visual de ambos ojos')
    await expect(page.getByText('Campo visual de ambos ojos')).toBeVisible()
    await expect(page.getByText('Pendiente de su resultado')).toBeVisible()
    const download = page.waitForEvent('download')
    await page.getByRole('button', { name: 'Descargar orden (PDF)' }).click()
    expect((await download).suggestedFilename()).toMatch(/\.pdf$/)

    await page.getByLabel(/Subir resultado/).setInputFiles(resultFile())
    await expect(page.getByText('Resultado enviado.')).toBeVisible()
    await expect(page.getByText('Enviada, en revisión')).toBeVisible()

    const [order] = await patientOrders(patient.cookie)
    await reviewOrder(order.id)
    await expect(page.getByText('Revisada por el oftalmólogo')).toBeVisible()
    await completeConsultation(appointment)
  } finally {
    await saveRules(admin, rules)
  }
})
