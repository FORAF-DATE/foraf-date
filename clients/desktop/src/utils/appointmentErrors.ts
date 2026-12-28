import { ApiConnectionError, ApiProblemError, BUSY_MESSAGE, UNAVAILABLE_MESSAGE } from './errors'

const CONNECTION = 'No pudimos conectar. Inténtalo nuevamente.'
const WINDOW = 'El check-in está disponible desde 30 minutos antes hasta 15 minutos después de la cita.'
const BAD_CODE = 'El código no corresponde a una cita válida.'

export type ReceptionAction = 'book' | 'reschedule' | 'checkIn' | 'code' | 'correct' | 'consult' | 'cancel' | 'rules'

/** The Spanish message for a reception action the server refused. */
export function receptionMessage(error: unknown, action: ReceptionAction): string {
  if (error instanceof ApiConnectionError || !(error instanceof ApiProblemError)) return CONNECTION
  const detail = error.detail ?? ''
  if (error.status === 401) return 'Tu sesión terminó. Inicia sesión de nuevo.'
  if (error.status === 403) return 'No tienes permiso para realizar esta acción.'
  if (action === 'code' && [400, 404, 409].includes(error.status)) return BAD_CODE
  if (error.status === 429) return BUSY_MESSAGE
  if (error.status >= 500) return UNAVAILABLE_MESSAGE
  if (error.status === 404) return 'No encontramos la cita, el servicio o el especialista. Actualiza la agenda.'
  if (error.status === 409) {
    if (error.code === 'PATIENT_OVERLAP') return 'El paciente ya tiene una cita en ese horario.'
    if (error.code === 'ALREADY_HOLDING') return 'El paciente tiene un horario apartado. Espera unos minutos.'
    if (error.code === 'NOT_OFFERED') return 'El especialista ya no atiende en ese horario. Elige otro.'
    if (error.code === 'DUPLICATE_REQUEST') return 'La solicitud ya se está procesando. Espera un momento.'
    if (error.code === 'APPOINTMENT_CHANGED') return 'La cita cambió mientras la revisabas. Actualiza la agenda.'
    if (error.code === 'SLOT_TAKEN') return 'Ese horario acaba de ser ocupado. Elige otro.'
    return 'La cita no permite esta acción.'
  }
  if (error.status === 422) {
    if (error.code === 'DEADLINE_PASSED') return 'Ya pasó el plazo para cambiar esta cita. Pide ayuda a administración.'
    if (error.code === 'MAX_RESCHEDULES') return 'La cita alcanzó el máximo de reprogramaciones.'
    if (error.code === 'HOLD_EXPIRED') return 'Se venció el tiempo para confirmar. Elige el horario nuevamente.'
    if (error.code === 'TOO_SOON') return 'Ese horario ya empezó. Elige otro.'
    if (error.code === 'BEYOND_HORIZON') return 'Todavía no se puede reservar en una fecha tan lejana.'
    if (/check-in is not open/i.test(detail)) return WINDOW
    if (/rescheduled before check-in/i.test(detail)) return 'La cita requiere reprogramación antes del check-in.'
    if (error.code === 'NO_PATIENT_PROFILE') return 'El paciente todavía no tiene un perfil.'
    return 'Ese horario no está disponible para reservar.'
  }
  return CONNECTION
}
