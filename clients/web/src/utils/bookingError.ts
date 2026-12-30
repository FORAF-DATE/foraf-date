import { BUSY_MESSAGE, UNAVAILABLE_MESSAGE } from './apiErrors'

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
  SLOT_TAKEN: 'Ese horario ya se encuentra apartado. Espera unos minutos e inténtalo nuevamente.',
  ALREADY_HOLDING: 'Ya tienes una cita en proceso. Termínala en «Mis citas» para agendar otra.',
  DUPLICATE_REQUEST: 'Tu solicitud ya se está procesando. Espera un momento.',
  NOT_OFFERED: 'El especialista ya no atiende en ese horario. Elige otro.',
  APPOINTMENT_CHANGED: 'La cita cambió mientras la revisabas. Vuelve a abrirla.',
}

export const MAX_RESCHEDULES_MESSAGE = 'Alcanzaste el máximo de reprogramaciones. Comunícate con la clínica.'

/** Why an appointment can no longer be changed; `hours` comes from the clinic rules. */
export const deadlineMessage = (hours?: number) =>
  `Ya no puedes cancelar ni reprogramar: el plazo vence ${hours === undefined ? 'unas horas' : `${hours} horas`} antes ` +
  'de la cita. Comunícate con la clínica.'

const RULES: Record<string, string> = {
  MAX_RESCHEDULES: MAX_RESCHEDULES_MESSAGE,
  HOLD_EXPIRED: 'Se venció el tiempo para confirmar. Elige el horario nuevamente.',
  NO_PATIENT_PROFILE: 'Completa tu perfil antes de reservar una cita.',
  TOO_SOON: 'Ese horario está demasiado cerca. Elige uno con más anticipación.',
  BEYOND_HORIZON: 'Todavía no se puede reservar en una fecha tan lejana.',
}

export function bookingMessage(error: unknown, step: 'load' | 'hold' | 'confirm' | 'change',
  deadlineHours?: number): string {
  if (!(error instanceof BookingError)) return CONNECTION
  if (error.status === 429) return BUSY_MESSAGE
  if (error.status >= 500) return UNAVAILABLE_MESSAGE
  if (error.status === 404) {
    return step === 'load' || step === 'hold'
      ? 'El servicio o el especialista ya no está disponible. Elige otro.'
      : 'No encontramos la cita.'
  }
  // The server already released a hold that can no longer be confirmed.
  if (step === 'confirm' && error.status === 409 && !error.code) return RULES.HOLD_EXPIRED
  // Without a code, a conflict on an existing appointment is about its status.
  if (step === 'change' && error.status === 409 && !error.code) return 'Esta cita ya no se puede modificar.'
  if (error.code === 'DEADLINE_PASSED') return deadlineMessage(deadlineHours)
  if (RULES[error.code ?? '']) return RULES[error.code ?? '']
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
