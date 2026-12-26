import type { AppointmentSpecialist, BoardAppointment, PatientMatch, Slot } from '../types/appointment'
import { ApiProblemError } from '../utils/errors'
import { apiRequest } from './apiClient'

const service = 'appointments' as const

export function searchPatients(term: string): Promise<PatientMatch[]> {
  return apiRequest({ service, method: 'GET', path: `patients?term=${encodeURIComponent(term)}` })
}

export function listServiceSpecialists(serviceId: string): Promise<AppointmentSpecialist[]> {
  return apiRequest({ service, method: 'GET', path: `specialists?serviceId=${serviceId}` })
}

export function listSlots(specialistId: string, serviceId: string, date: string): Promise<Slot[]> {
  return apiRequest({ service, method: 'GET',
    path: `availability?specialistId=${specialistId}&serviceId=${serviceId}&from=${date}&to=${date}` })
}

/** Holds the slot and confirms it at once; `key` makes a retry of the same booking harmless. */
export async function bookAppointment(patientId: string, specialistId: string, serviceId: string, startAt: string,
  key: string): Promise<void> {
  const hold = await apiRequest<{ id: string }>({ service, method: 'POST', path: 'holds', idempotencyKey: key,
    body: { patientId, specialistId, serviceId, startAt } })
  await apiRequest({ service, method: 'POST', path: `${hold.id}/confirm` })
}

export function rescheduleAppointment(id: string, specialistId: string, startAt: string): Promise<unknown> {
  return apiRequest({ service, method: 'PATCH', path: `${id}/schedule`, body: { specialistId, startAt } })
}

export function checkInById(id: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/check-in` })
}

export function checkInByCode(token: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: 'check-in', body: { token } })
}

export function correctNoShow(id: string, reason: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/no-show-correction`, body: { reason } })
}

export function markNotAttended(id: string, reason: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/not-attended`, body: { reason } })
}

const BOARD_QUERY = `query Board($date: String!) { dayBoard(date: $date) {
  id patientName specialistId specialistName serviceId serviceName startAt status needsReschedule } }`

export async function listDayBoard(date: string): Promise<BoardAppointment[]> {
  const result = await apiRequest<{ data?: { dayBoard: BoardAppointment[] } | null }>(
    { service, method: 'POST', path: 'graphql', body: { query: BOARD_QUERY, variables: { date } } })
  // GraphQL answers 200 also when the query failed.
  if (!result.data) throw new ApiProblemError(502)
  return result.data.dayBoard
}
