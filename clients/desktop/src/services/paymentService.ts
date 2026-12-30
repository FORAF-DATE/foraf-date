import type { DailyClosing, DeskRefunds, Movement, PendingAuthorization } from '../types/payment'
import { apiRequest } from './apiClient'

const service = 'payments' as const

/** Registers the cash received for a held appointment, which confirms it. `key` makes a retry harmless. */
export function chargeAtCounter(appointmentId: string, key: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: 'counter', idempotencyKey: key, body: { appointmentId } })
}

export function findRefunds(identification: string): Promise<DeskRefunds> {
  return apiRequest({ service, method: 'GET', path: `refunds/lookup?identification=${identification}` })
}

export function confirmDelivery(paymentId: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${paymentId}/refunds/delivery` })
}

export function listPendingAuthorizations(): Promise<PendingAuthorization[]> {
  return apiRequest({ service, method: 'GET', path: 'refunds/pending-authorization' })
}

export function authorizeRefund(paymentId: string, reason: string): Promise<unknown> {
  return apiRequest({ service, method: 'POST', path: `${paymentId}/refunds/authorization`, body: { reason } })
}

export function listMovements(date: string): Promise<Movement[]> {
  return apiRequest({ service, method: 'GET', path: `movements?date=${date}` })
}

export function dailyClosing(date: string): Promise<DailyClosing> {
  return apiRequest({ service, method: 'GET', path: `movements/daily-closing?date=${date}` })
}
