import { APPT_URL, book, staffCookie } from './appointments'

export const RECORDS_URL = process.env.E2E_MREC_URL || 'http://localhost:8086/api/v1/records'

async function send<T>(url: string, method: string, cookie: string, body?: unknown): Promise<T> {
  const response = await fetch(url, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1', Cookie: cookie },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) throw new Error(`${method} ${url} answered ${response.status}`)
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

/** Books for today, checks in and starts the consultation; only possible when `canCheckInNow()`. */
export async function startedConsultation(reception: string, patientId: string, specialistId: string,
  serviceId: string): Promise<string> {
  const { id } = await book(reception, patientId, specialistId, serviceId)
  await send(`${APPT_URL}/${id}/check-in`, 'POST', reception)
  await send(`${APPT_URL}/${id}/start`, 'POST', await staffCookie('OPHTHALMOLOGIST_2'))
  return id
}

export const completeConsultation = async (appointmentId: string) =>
  send(`${APPT_URL}/${appointmentId}/complete`, 'POST', await staffCookie('OPHTHALMOLOGIST_2'))

/** Saves and signs the record of a consultation in progress, as its ophthalmologist. */
export async function signRecord(appointmentId: string, diagnosis: string, privateObservations: string) {
  const cookie = await staffCookie('OPHTHALMOLOGIST_2')
  const draft = await send<{ id: string; version: number }>(
    `${RECORDS_URL}/consultations/by-appointment/${appointmentId}`, 'PUT', cookie, {
      version: null, reason: 'E2E', diagnosis, instructions: 'E2E', privateObservations,
      prescription: [{ medication: 'Timolol', dose: '1 gota', frequency: '12 h', duration: '7 días' }],
    })
  await send(`${RECORDS_URL}/consultations/${draft.id}/sign`, 'POST', cookie, { version: draft.version })
  return draft.id
}

export const addNote = async (recordId: string, note: string) =>
  send(`${RECORDS_URL}/consultations/${recordId}/addenda`, 'POST', await staffCookie('OPHTHALMOLOGIST_2'),
    { note, visibleToPatient: true })
