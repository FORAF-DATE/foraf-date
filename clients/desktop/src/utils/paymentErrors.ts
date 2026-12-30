import { ApiProblemError } from './errors'

export type PaymentAction = 'charge' | 'search' | 'deliver' | 'authorize'

const UNKNOWN: Record<PaymentAction, string> = {
  charge: 'No se pudo registrar el pago. Verifica antes de reintentar.',
  search: 'No pudimos buscar los reembolsos. Intenta de nuevo.',
  deliver: 'No se pudo confirmar. Revisa el estado antes de entregar de nuevo.',
  authorize: 'No se pudo autorizar. Intenta de nuevo.',
}

const DENIED: Record<PaymentAction, string> = {
  charge: 'No tienes permiso para registrar pagos.',
  search: 'No tienes acceso a la caja.',
  deliver: 'No tienes acceso a la caja.',
  authorize: 'Solo el administrador puede autorizar reembolsos.',
}

const REFUSED: Record<string, string> = {
  ALREADY_DELIVERED: 'Este reembolso ya fue entregado.',
  NOT_AUTHORIZED: 'Pendiente de autorización del administrador.',
  WINDOW_CLOSED: 'El plazo de 2 días terminó.',
  ALREADY_AUTHORIZED: 'Este reembolso ya fue autorizado.',
  NOT_ELIGIBLE: 'Esta cita no admite un reembolso excepcional.',
}

/** The Spanish message for a payment action the server refused or never answered. */
export function paymentMessage(error: unknown, action: PaymentAction): string {
  if (!(error instanceof ApiProblemError)) return UNKNOWN[action]
  if (error.status === 401) return 'Tu sesión terminó. Inicia sesión de nuevo.'
  if (error.status === 403) return DENIED[action]
  if (error.status !== 409) return UNKNOWN[action]
  if (action === 'charge') return 'Esta cita ya está pagada.'
  return REFUSED[error.code ?? ''] ?? UNKNOWN[action]
}
