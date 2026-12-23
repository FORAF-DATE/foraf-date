import { ApiConnectionError, ApiRequestError } from './apiErrors'
import { serverFieldMessage, type ProfileFieldDefinition } from './profileForm'

/** What the form has to do when saving the profile fails. */
type SaveFailure =
  | { kind: 'session-lost' }
  | { kind: 'profile-exists' }
  | { kind: 'field'; field: ProfileFieldDefinition; message: string }
  | { kind: 'message'; message: string; connectionFailed: boolean }

export function interpretSaveError(error: unknown, formFields: readonly ProfileFieldDefinition[]): SaveFailure {
  if (error instanceof ApiRequestError) {
    if (error.code === 'UNAUTHENTICATED') return { kind: 'session-lost' }
    if (error.code === 'PROFILE_EXISTS') return { kind: 'profile-exists' }
    const field = formFields.find(({ name }) => name === (error.code === 'ID_ALREADY_USED' ? 'identificationNumber' : error.field))
    if (field) return { kind: 'field', field, message: serverFieldMessage(field, error.code) }
    return { kind: 'message', message: 'No pudimos guardar tu perfil. Revisa los datos e inténtalo de nuevo.', connectionFailed: false }
  }
  const connectionFailed = error instanceof ApiConnectionError
  return { kind: 'message', message: connectionFailed ? error.message : 'No pudimos guardar tu perfil.', connectionFailed }
}
