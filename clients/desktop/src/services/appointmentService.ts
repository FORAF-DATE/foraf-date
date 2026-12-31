import type {
  AppointmentRules, AppointmentSpecialist, BoardAppointment, FlaggedAppointment, PatientMatch, Slot,
} from '../types/appointment'
import { ApiProblemError } from '../utils/errors'
import { apiRequest } from './apiClient'

const service = 'appointments' as const

export function searchPatients(term: string): Promise<PatientMatch[]> {
  return apiRequest({ service, method: 'GET', path: `patients?term=${encodeURIComponent(term)}` })
}

export function listServiceSpecialists(serviceId: string): Promise<AppointmentSpecialist[]> {
  return apiRequest({ service, method: 'GET', path: `specialists?serviceId=${serviceId}` })
}

/** Times the patient already has are left out; `appointmentId` is the appointment being moved. */
export function listSlots(specialistId: string, serviceId: string, date: string,
  own: { patientId?: string; appointmentId?: string } = {}): Promise<Slot[]> {
  return apiRequest({ service, method: 'GET',
    path: `availability?specialistId=${specialistId}&serviceId=${serviceId}&from=${date}&to=${date}`
      + (own.patientId ? `&patientId=${own.patientId}` : '')
      + (own.appointmentId ? `&appointmentId=${own.appointmentId}` : '') })
}

export interface Hold {
  id: string
  /** The appointment is only confirmed by its payment. */
  paymentRequired?: boolean
  deadlinePassed?: boolean
  changeDeadlineHours?: number
}

/** Takes the slot for a moment; `key` makes a retry of the same booking harmless. */
export function holdSlot(patientId: string, specialistId: string, serviceId: string, startAt: string,
  key: string): Promise<Hold> {
  return apiRequest({ service, method: 'POST', path: 'holds', idempotencyKey: key,
    body: { patientId, specialistId, serviceId, startAt } })
}

export function confirmHold(id: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/confirm` })
}

export function releaseHold(id: string): Promise<unknown> {
  return apiRequest({ service, method: 'DELETE', path: `holds/${id}` })
}

/** The patient checked in and went away before being seen. */
export function markLeft(id: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/left` })
}

/** Past the deadline only an administrator may move or cancel, and has to give a `reason`. */
export function rescheduleAppointment(id: string, specialistId: string, startAt: string,
  reason?: string): Promise<unknown> {
  return apiRequest({ service, method: 'PATCH', path: `${id}/schedule`, body: { specialistId, startAt, reason } })
}

export function cancelAppointment(id: string, reason: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/cancel`, body: { reason } })
}

export function getRules(): Promise<AppointmentRules> {
  return apiRequest({ service, method: 'GET', path: 'settings' })
}

export function saveRules(rules: AppointmentRules): Promise<AppointmentRules> {
  return apiRequest({ service, method: 'PUT', path: 'settings', body: rules })
}

export function listFlagged(): Promise<FlaggedAppointment[]> {
  return apiRequest({ service, method: 'GET', path: 'flagged' })
}

export function checkInById(id: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/check-in` })
}

export function checkInByCode(token: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: 'check-in', body: { token } })
}

export function markNotAttended(id: string, reason: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/not-attended`, body: { reason } })
}

export function startConsultation(id: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/start` })
}

export function completeConsultation(id: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${id}/complete` })
}

const FIELDS = 'id patientName specialistId specialistName serviceId serviceName startAt status needsReschedule'
const AGENDA_QUERY = `query Agenda($date: String!) {
  dayBoard(date: $date) { ${FIELDS} } waitingQueue(date: $date) { ${FIELDS} checkedInAt } }`

export interface DayAgenda {
  dayBoard: BoardAppointment[]
  waitingQueue: (BoardAppointment & { checkedInAt: string })[]
}

/** The appointments of a date and, in order of arrival, the patients still waiting. */
export async function readDayAgenda(date: string): Promise<DayAgenda> {
  const result = await apiRequest<{ data?: DayAgenda | null }>(
    { service, method: 'POST', path: 'graphql', body: { query: AGENDA_QUERY, variables: { date } } })
  if (!result.data) throw new ApiProblemError(502)
  return result.data
}

const BOARD_QUERY = `query Board($date: String!) { dayBoard(date: $date) {
  id patientName specialistId specialistName serviceId serviceName startAt status needsReschedule clinicCancellation } }`

export async function listDayBoard(date: string): Promise<BoardAppointment[]> {
  const result = await apiRequest<{ data?: { dayBoard: BoardAppointment[] } | null }>(
    { service, method: 'POST', path: 'graphql', body: { query: BOARD_QUERY, variables: { date } } })
  // GraphQL answers 200 also when the query failed.
  if (!result.data) throw new ApiProblemError(502)
  return result.data.dayBoard
}
