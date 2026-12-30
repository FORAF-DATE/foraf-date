import { apiRequest, resolveBaseUrl } from './apiClient'
import { BookingError } from '../utils/bookingError'

const PAYMENTS = resolveBaseUrl(import.meta.env.VITE_PAYMENTS_API_BASE_URL, '/api/v1/payments')

export interface Payment {
  paymentId: string
  amount: string
  currency: string
  status: string
}

export interface Intent {
  payment: Payment
  clientSecret: string
}

async function read<T>(url: string, options: RequestInit = {}): Promise<T> {
  const response = await apiRequest(url, options).catch(() => {
    throw new BookingError(0)
  })
  if (!response.ok) throw new BookingError(response.status)
  return await response.json() as T
}

/** Asking again while the attempt is alive returns the same one. */
export const startPayment = (appointmentId: string, key: string) => read<Intent>(`${PAYMENTS}/intents`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
  body: JSON.stringify({ appointmentId }),
})

/** Gives the attempt up, which frees the slot. */
export const cancelPayment = (paymentId: string) =>
  read<Payment>(`${PAYMENTS}/intents/${paymentId}/cancel`, { method: 'POST' })

export const getPaymentOfAppointment = (appointmentId: string) =>
  read<Payment>(`${PAYMENTS}/appointments/${appointmentId}`)
