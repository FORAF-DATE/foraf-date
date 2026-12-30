import type { MyPayment } from '../types/payment'

/** A payment still pending or given up never moved money. */
export const hasMoved = (payment: MyPayment) => !['PENDING', 'CANCELLED'].includes(payment.status)

/** Where the money was paid or given back. */
export function placedLabel(status: 'PAID' | 'REFUNDED', method: string, paid = 'Pagado'): string {
  const clinic = method === 'COUNTER'
  if (status === 'REFUNDED') return clinic ? 'Reembolsado en la clínica' : 'Reembolsado a tu tarjeta'
  return `${paid} ${clinic ? 'en la clínica' : 'en línea'}`
}

/** What happened with the money, and what the patient has to do about it. */
export function moneyStatus(payment: MyPayment, now = new Date()): { label: string; hint?: string } {
  const atReception = payment.method === 'COUNTER' ? 'Acércate a recepción con tu cédula.' : undefined
  if (payment.status === 'REFUND_PENDING') return { label: 'Reembolso en proceso', hint: atReception }
  if (payment.status === 'REFUNDED') return { label: placedLabel('REFUNDED', payment.method) }
  const label = placedLabel('PAID', payment.method)
  const expired = { label, hint: 'El plazo para solicitar el reembolso terminó.' }
  if (payment.status === 'FORFEITED') return expired
  if (!payment.refundDeadline) return { label }
  if (new Date(payment.refundDeadline) <= now) return expired
  return { label, hint: 'Tienes 2 días para solicitar el reembolso con el administrador.' }
}
