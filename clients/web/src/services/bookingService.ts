import { apiRequest } from './apiClient'
import { BookingError } from '../utils/bookingError'
import type { CatalogService, Hold, Slot, Specialist } from '../types/booking'

const APPOINTMENTS = '/api/v1/appointments'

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
  if (typeof EventSource === 'undefined') return () => undefined
  const stream = new EventSource(`${APPOINTMENTS}/availability/stream`, { withCredentials: true })
  let connected = false
  stream.addEventListener('open', () => {
    if (connected) onChange()
    connected = true
  })
  stream.addEventListener('availability-changed', onChange)
  return () => stream.close()
}

export const getServices = () => read<CatalogService[]>('/api/v1/services')

export const getSpecialists = (serviceId: string) =>
  read<Specialist[]>(`${APPOINTMENTS}/specialists?serviceId=${serviceId}`)

export const getAvailability = (serviceId: string, specialistId: string, from: string, to: string) =>
  read<Slot[]>(`${APPOINTMENTS}/availability?${new URLSearchParams({ serviceId, specialistId, from, to })}`)

/** The same key on a retry returns the same hold instead of taking another one. */
export const holdSlot = (serviceId: string, specialistId: string, startAt: string, key: string) =>
  read<Hold>(`${APPOINTMENTS}/holds`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
    body: JSON.stringify({ serviceId, specialistId, startAt }),
  })

export async function releaseHold(holdId: string): Promise<void> {
  await request(`${APPOINTMENTS}/holds/${holdId}`, { method: 'DELETE' })
}

export async function confirmAppointment(holdId: string): Promise<void> {
  await request(`${APPOINTMENTS}/${holdId}/confirm`, { method: 'POST' })
}
