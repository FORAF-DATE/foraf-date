import { ApiConnectionError, ApiProblemError, BUSY_MESSAGE, UNAVAILABLE_MESSAGE } from './errors'
import { GENERIC_ERROR_MESSAGE } from './apiErrors'

interface StaffAccountError {
  message: string
  /** The password was wrong, so the administrator must type it again. */
  wrongPassword?: boolean
  /** The session ended and the administrator must sign in again. */
  sessionExpired?: boolean
}

/** Turns an error of the staff accounts calls of MS-Auth into the Spanish message shown to the administrator. */
export function describeStaffAccountError(error: unknown): StaffAccountError {
  if (error instanceof ApiConnectionError) return { message: error.message }
  if (!(error instanceof ApiProblemError)) return { message: GENERIC_ERROR_MESSAGE }

  switch (error.code) {
    case 'INVALID_CREDENTIALS':
      return { message: 'La contraseña no es correcta.', wrongPassword: true }
    case 'STAFF_NOT_FOUND':
      return { message: 'No encontramos esa cuenta. Actualiza la lista e inténtalo de nuevo.' }
    case 'STAFF_PROTECTED':
      return { message: 'Esta cuenta no se puede activar ni desactivar.' }
    case 'DIRECTORY_PERMISSION_DENIED':
      return { message: 'El directorio no te permite cambiar esta cuenta.' }
    case 'DIRECTORY_UNAVAILABLE':
      return { message: 'El directorio del personal no está disponible en este momento. Inténtalo de nuevo más tarde.' }
    case 'ACCOUNT_DISABLED':
      return { message: 'Tu cuenta está desactivada.' }
    case 'ROLE_FORBIDDEN':
      return { message: 'No tienes permiso para realizar esta acción.' }
    case 'REQUIRED':
      return { message: 'Escribe tu contraseña.', wrongPassword: true }
    default:
      break
  }
  if (error.status === 401) return { message: 'Tu sesión terminó. Inicia sesión de nuevo.', sessionExpired: true }
  if (error.status === 429) return { message: BUSY_MESSAGE }
  if (error.status === 503) return { message: UNAVAILABLE_MESSAGE }
  if (error.status === 403) return { message: 'No tienes permiso para realizar esta acción.' }
  return { message: GENERIC_ERROR_MESSAGE }
}
