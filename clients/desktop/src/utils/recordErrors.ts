import { ApiConnectionError, ApiProblemError } from './errors'

const SAVE_FAILED = 'No se pudo guardar. Intente nuevamente.'

/** The message for a record that could not be saved, signed or complemented. */
export function recordSaveMessage(error: unknown): string {
  if (error instanceof ApiConnectionError) return SAVE_FAILED
  if (!(error instanceof ApiProblemError)) return SAVE_FAILED
  if (error.status === 403) return 'Solo el oftalmólogo de la cita puede registrar la consulta.'
  if (error.status === 409) {
    if (/in progress/i.test(error.detail ?? '')) return 'La consulta solo se registra mientras está en curso.'
    return 'La consulta cambió en otra pantalla. Vuelva a abrirla.'
  }
  return SAVE_FAILED
}
