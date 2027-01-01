import { expect, test, type Page } from '@playwright/test'
import {
  canCheckInNow, generalService, newPatient, ownSpecialist, PATIENT_PASSWORD, readRules, saveRules, staffCookie,
  type Patient,
} from '../support/appointments'
import { addNote, completeConsultation, signRecord, startedConsultation } from '../support/records'

const OUTSIDE_HOURS = 'Check-in only works around the clinic hours of a weekday'

async function openHistory(page: Page, patient: Patient) {
  await page.goto('/iniciar-sesion')
  await page.getByLabel('Nombre de usuario').fill(patient.username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PATIENT_PASSWORD)
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page).toHaveURL(/\/bienvenida/)
  await page.getByRole('button', { name: 'Mi historial' }).click()
}

// FOR-369: empty case.
test('un paciente sin consultas ve su historial vacío', async ({ page }) => {
  await openHistory(page, await newPatient())
  await expect(page.getByText('Aún no tiene consultas registradas.')).toBeVisible()
})

// FOR-369: main journey, privacy and real time.
test('el paciente ve la consulta firmada y las notas nuevas sin recargar', async ({ page }) => {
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
    await openHistory(page, patient)
    await expect(page.getByText('Aún no tiene consultas registradas.')).toBeVisible()

    const record = await signRecord(appointment, 'Ojo seco', 'Solo para la clínica')
    await expect(page.getByText('Ojo seco')).toBeVisible()
    await page.getByRole('button', { name: 'Ver detalle' }).click()
    await expect(page.getByText('Timolol · 1 gota · 12 h · 7 días')).toBeVisible()
    await expect(page.getByText('Solo para la clínica')).toHaveCount(0)

    await addNote(record, 'Volver en un mes')
    await expect(page.getByText('Volver en un mes')).toBeVisible()
    await completeConsultation(appointment)
  } finally {
    await saveRules(admin, rules)
  }
})
