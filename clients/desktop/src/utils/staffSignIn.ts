import type { StaffSignInField } from '../types/staff'
import { BUSY_MESSAGE, UNAVAILABLE_MESSAGE } from './errors'

export type SignInValues = Record<StaffSignInField, string>
export type SignInErrors = Partial<Record<StaffSignInField, string>>

const REQUIRED: SignInValues = {
  username: 'Ingresa tu usuario.',
  password: 'Ingresa tu contraseña.',
}

export function validateSignIn(values: SignInValues): SignInErrors {
  const errors: SignInErrors = {}
  if (values.username.trim().length === 0) errors.username = REQUIRED.username
  if (values.password.trim().length === 0) errors.password = REQUIRED.password
  return errors
}

export function describeSignInError(code: string, field: string | undefined): { field?: StaffSignInField; message: string } {
  switch (code) {
    case 'REQUIRED':
      if (field === 'username' || field === 'password') return { field, message: REQUIRED[field] }
      return { message: 'Revisa los datos e inténtalo de nuevo.' }
    case 'TOO_MANY_REQUESTS':
      return { message: BUSY_MESSAGE }
    case 'SESSION_UNAVAILABLE':
    case 'SERVICE_UNAVAILABLE':
      return { message: UNAVAILABLE_MESSAGE }
    case 'DIRECTORY_UNAVAILABLE':
      return { message: 'El directorio del personal no está disponible en este momento. Inténtalo de nuevo más tarde.' }
    case 'INVALID_CREDENTIALS':
      return { message: 'El usuario o la contraseña no son correctos.' }
    case 'ACCOUNT_INACTIVE':
      return { message: 'Activa tu cuenta para continuar.' }
    case 'ACCOUNT_DISABLED':
    case 'ACCOUNT_TYPE_FORBIDDEN':
      return { message: 'Esta cuenta no está habilitada para acceder al escritorio.' }
    case 'MALFORMED_REQUEST':
      return { message: 'Revisa los datos e inténtalo de nuevo.' }
    default:
      return { message: 'No pudimos iniciar sesión. Inténtalo de nuevo.' }
  }
}
