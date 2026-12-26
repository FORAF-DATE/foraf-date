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
  ALREADY_HOLDING: 'Ese horario ya se encuentra apartado. Espera unos minutos e inténtalo nuevamente.',
}

const CHANGE_RULES: Record<string, string> = {
  DEADLINE_PASSED: 'Ya no puedes cambiar esta cita. Comunícate con la clínica.',
  MAX_RESCHEDULES: 'Alcanzaste el máximo de reprogramaciones.',
}

export function bookingMessage(error: unknown, step: 'load' | 'hold' | 'confirm' | 'change'): string {
  if (!(error instanceof BookingError)) return CONNECTION
  if (error.status === 404) return 'No encontramos la cita.'
  // Without a code, a conflict on an existing appointment is about its status.
  if (step === 'change' && error.status === 409 && !error.code) return 'Esta cita ya no se puede modificar.'
  if (step === 'change' && CHANGE_RULES[error.code ?? '']) return CHANGE_RULES[error.code ?? '']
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
