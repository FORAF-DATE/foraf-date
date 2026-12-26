/** A booking request the server refused; `status` 0 means it could not be reached. */
export class BookingError extends Error {
  readonly status: number
  readonly code?: string

  constructor(status: number, code?: string) {
    super('Booking request failed')
    this.status = status
    this.code = code
  }
}

const CONNECTION = 'No pudimos conectar. Inténtalo nuevamente.'

const CONFLICTS: Record<string, string> = {
  PATIENT_OVERLAP: 'Ya tienes una cita en ese horario.',
  ALREADY_HOLDING: 'Ya tienes un horario apartado. Espera unos minutos e inténtalo nuevamente.',
}

export function bookingMessage(error: unknown, step: 'load' | 'hold' | 'confirm'): string {
  if (!(error instanceof BookingError)) return CONNECTION
  if (error.status === 403) return 'No tienes permiso para realizar esta acción.'
  if (error.status === 409) {
    return CONFLICTS[error.code ?? ''] ?? 'Ese horario acaba de ser ocupado. Elige otro.'
  }
  if (error.status === 422) {
    return step === 'confirm'
      ? 'Se venció el tiempo para confirmar. Elige el horario nuevamente.'
      : 'Ese horario no está disponible para reservar.'
  }
  return CONNECTION
}
