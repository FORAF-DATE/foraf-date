import { apiRequest, resolveBaseUrl } from './apiClient'
import { BookingError } from '../utils/bookingError'
import type { Appointment, CatalogService, Hold, Slot, Specialist } from '../types/booking'

const CATALOG = resolveBaseUrl(import.meta.env.VITE_CATALOG_API_BASE_URL, '/api/v1')
const APPOINTMENTS = resolveBaseUrl(import.meta.env.VITE_APPOINTMENTS_API_BASE_URL, '/api/v1/appointments')

async function request(url: string, options: RequestInit = {}): Promise<Response> {
  const response = await apiRequest(url, options).catch(() => {
    throw new BookingError(0)
  })
  if (!response.ok) {
    const body: unknown = await response.json().catch(() => null)
    const code = (body as { code?: unknown } | null)?.code
    throw new BookingError(response.status, typeof code === 'string' ? code : undefined)
  }
  return response
}

async function read<T>(url: string, options?: RequestInit): Promise<T> {
  return await (await request(url, options)).json() as T
}

/**
 * Calls `onChange` when the free times may have changed, including after a reconnection. Where live notices are not
 * available, such as the bundled Android app, the times refresh only when the screen is opened again.
 */
export function watchAvailability(onChange: () => void): () => void {
  return watch(`${APPOINTMENTS}/availability/stream`, 'availability-changed', onChange)
}

/** Like `watchAvailability`, for the services administration activates or deactivates. */
export function watchServices(onChange: () => void): () => void {
  return watch(`${CATALOG}/services/stream`, 'service-update', onChange)
}

function watch(url: string, event: string, onChange: () => void): () => void {
  if (typeof EventSource === 'undefined') return () => undefined
  const stream = new EventSource(url, { withCredentials: true })
  let connected = false
  stream.addEventListener('open', () => {
    if (connected) onChange()
    connected = true
  })
  stream.addEventListener(event, onChange)
  return () => stream.close()
}

export const getServices = () => read<CatalogService[]>(`${CATALOG}/services`)

export const getSpecialists = (serviceId: string) =>
  read<Specialist[]>(`${APPOINTMENTS}/specialists?serviceId=${serviceId}`)

/** `appointmentId` is the appointment being moved, whose own time does not count against the patient. */
export const getAvailability = (serviceId: string, specialistId: string, from: string, to: string,
  appointmentId?: string) => read<Slot[]>(`${APPOINTMENTS}/availability?${new URLSearchParams(
  { serviceId, specialistId, from, to, ...(appointmentId && { appointmentId }) })}`)

/** The same key on a retry returns the same hold instead of taking another one. */
export async function holdSlot(serviceId: string, specialistId: string, startAt: string, key: string): Promise<Hold> {
  // Counting from before the request never shows more time than the server gives.
  const requestedAt = { monotonic: performance.now(), wall: Date.now() }
  const hold = await read<Hold>(`${APPOINTMENTS}/holds`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
    body: JSON.stringify({ serviceId, specialistId, startAt }),
  })
  return { ...hold, requestedAt }
}

/** Asks to keep the slot longer because payments do not answer; the server checks it before doing so. */
export async function reportPaymentFailure(holdId: string): Promise<void> {
  await request(`${APPOINTMENTS}/holds/${holdId}/payment-failure`, { method: 'POST' })
}

export async function releaseHold(holdId: string): Promise<void> {
  await request(`${APPOINTMENTS}/holds/${holdId}`, { method: 'DELETE' })
}

export async function confirmAppointment(holdId: string): Promise<void> {
  await request(`${APPOINTMENTS}/${holdId}/confirm`, { method: 'POST' })
}

export const getMyAppointments = () => read<Appointment[]>(`${APPOINTMENTS}/me`)

/** Unlike the list, the detail carries the check-in code. */
export const getAppointment = (id: string) => read<Appointment>(`${APPOINTMENTS}/${id}`)

export async function cancelAppointment(id: string): Promise<void> {
  await request(`${APPOINTMENTS}/${id}/cancel`, { method: 'POST' })
}

export async function rescheduleAppointment(id: string, specialistId: string, startAt: string): Promise<void> {
  await request(`${APPOINTMENTS}/${id}/schedule`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ specialistId, startAt }),
  })
}
