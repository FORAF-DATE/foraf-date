export const PAYMENT_MESSAGES = {
  cancelled: 'Cancelaste el pago. El horario quedó libre.',
  approved: 'Pago aprobado. Tu cita está confirmada.',
  missing: 'Completa los datos de la tarjeta.',
  rejected: 'Tu pago fue rechazado. Intenta con otra tarjeta.',
  kept: 'No pudimos procesar tu pago. Te guardamos el horario por 30 minutos.',
  unavailable: 'El servicio de pago no está disponible temporalmente.',
  over: 'Tu cita no se concretó.',
  alreadyPaid: 'Esta cita ya está pagada.',
  denied: 'No tienes acceso a esta cita.',
  verifying: 'Estamos verificando tu pago. No vuelvas a pagar.',
}

const LABELS: Record<string, string> = {
  PROCESSING: 'Verificando pago',
  PAID: 'Pagada',
  REFUND_PENDING: 'Reembolso en proceso',
  REFUNDED: 'Reembolsada',
  FORFEITED: 'Sin reembolso',
}

/** Empty when there is nothing to say: the appointment was never paid. */
export const paymentLabel = (status?: string) => LABELS[status ?? ''] ?? ''
