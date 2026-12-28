import type { ApiField, ServerErrorDescription } from '../types/auth'
import { REQUIRED_MESSAGES, describeRequired } from './authMessages'
import { BUSY_MESSAGE, UNAVAILABLE_MESSAGE } from './apiErrors'

type RegistrationValues = Record<ApiField, string>

export const emptyRegistration: RegistrationValues = {
  username: '',
  password: '',
  passwordConfirmation: '',
}

export const USERNAME_LENGTH_MESSAGE = 'Usa entre 4 y 30 caracteres.'
const PASSWORD_LENGTH_MESSAGE = 'Usa entre 15 y 128 caracteres.'
const PASSWORD_MISMATCH_MESSAGE = 'Las contraseñas no coinciden.'

export function validateRegistration(values: RegistrationValues): Partial<RegistrationValues> {
  const errors: Partial<RegistrationValues> = {}

  if (values.username.trim().length === 0) {
    errors.username = REQUIRED_MESSAGES.username
  } else if (values.username.length < 4 || values.username.length > 30) {
    errors.username = USERNAME_LENGTH_MESSAGE
  }

  if (values.password.trim().length === 0) {
    errors.password = REQUIRED_MESSAGES.password
  } else if (values.password.length < 15 || values.password.length > 128) {
    errors.password = PASSWORD_LENGTH_MESSAGE
  }

  if (values.passwordConfirmation.trim().length === 0) {
    errors.passwordConfirmation = REQUIRED_MESSAGES.passwordConfirmation
  } else if (values.password !== values.passwordConfirmation) {
    errors.passwordConfirmation = PASSWORD_MISMATCH_MESSAGE
  }

  return errors
}

export function describeRegistrationError(code: string, field: string | undefined): ServerErrorDescription<ApiField> {
  switch (code) {
    case 'REQUIRED':
      return describeRequired(field, ['username', 'password', 'passwordConfirmation'])
    case 'USERNAME_LENGTH':
      return { field: 'username', message: USERNAME_LENGTH_MESSAGE }
    case 'PASSWORD_LENGTH':
      return { field: 'password', message: PASSWORD_LENGTH_MESSAGE }
    case 'PASSWORD_MISMATCH':
      return { field: 'passwordConfirmation', message: PASSWORD_MISMATCH_MESSAGE }
    case 'TOO_MANY_REQUESTS':
      return { message: BUSY_MESSAGE }
    case 'SESSION_UNAVAILABLE':
    case 'SERVICE_UNAVAILABLE':
      return { message: UNAVAILABLE_MESSAGE }
    case 'USERNAME_TAKEN':
      return { field: 'username', message: 'Ese usuario ya está en uso. Elige otro.' }
    default:
      return { message: 'No pudimos crear la cuenta. Inténtalo de nuevo.' }
  }
}

export type SignInField = 'username' | 'password'
type SignInValues = Record<SignInField, string>

export const emptySignIn: SignInValues = {
  username: '',
  password: '',
}

export function validateSignIn(values: SignInValues): Partial<SignInValues> {
  const errors: Partial<SignInValues> = {}
  if (values.username.trim().length === 0) errors.username = REQUIRED_MESSAGES.username
  if (values.password.trim().length === 0) errors.password = REQUIRED_MESSAGES.password
  return errors
}

export function describeSignInError(code: string, field: string | undefined): ServerErrorDescription<SignInField> {
  switch (code) {
    case 'REQUIRED':
      return describeRequired(field, ['username', 'password'])
    case 'TOO_MANY_REQUESTS':
      return { message: BUSY_MESSAGE }
    case 'SESSION_UNAVAILABLE':
    case 'SERVICE_UNAVAILABLE':
      return { message: UNAVAILABLE_MESSAGE }
    case 'INVALID_CREDENTIALS':
      return { message: 'El usuario o la contraseña no son correctos.' }
    case 'ACCOUNT_INACTIVE':
      return { message: 'Activa tu cuenta para continuar.' }
    case 'ACCOUNT_DISABLED':
      return { message: 'Tu cuenta no está disponible. Contacta al soporte.' }
    case 'ACCOUNT_TYPE_FORBIDDEN':
      return { message: 'Esta cuenta no tiene acceso al portal de pacientes.' }
    case 'MALFORMED_REQUEST':
      return { message: 'Revisa los datos e inténtalo de nuevo.' }
    default:
      return { message: 'No pudimos iniciar sesión. Inténtalo de nuevo.' }
  }
}
