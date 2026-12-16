import type { ApiField } from '../types/auth'

export const REQUIRED_MESSAGES: Record<ApiField, string> = {
  username: 'Ingresa tu usuario.',
  password: 'Ingresa tu contraseña.',
  passwordConfirmation: 'Repite tu contraseña.',
}

export const GENERIC_FORM_MESSAGE = 'Revisa los datos e inténtalo de nuevo.'

/** Message and field for a `REQUIRED` server error, shared by the sign-in and registration forms. */
export function describeRequired<F extends ApiField>(
  field: string | undefined,
  allowed: readonly F[],
): { field?: F; message: string } {
  const known = allowed.find((name) => name === field)
  return known ? { field: known, message: REQUIRED_MESSAGES[known] } : { message: GENERIC_FORM_MESSAGE }
}
