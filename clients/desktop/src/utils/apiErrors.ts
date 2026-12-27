import { ApiConnectionError, ApiProblemError } from './errors'

type ErrorField = 'price' | 'fullName' | 'professionalLicenseNumber' | 'specialtyIds'

const ERROR_FIELDS: readonly string[] = ['price', 'fullName', 'professionalLicenseNumber', 'specialtyIds']

export interface DescribedError {
  message: string
  /** Set when the problem belongs to one form field, so it can be shown next to it. */
  field?: ErrorField
  /** True when a selected service stopped being offered, so the list on screen is outdated. */
  servicesOutdated?: boolean
  /** True when the session ended and the user must sign in again. */
  sessionExpired?: boolean
}

export const GENERIC_ERROR_MESSAGE = 'No pudimos completar la operación. Inténtalo de nuevo.'

/** Turns an error of a catalog call into the Spanish message shown to the user. */
export function describeApiError(error: unknown): DescribedError {
  if (error instanceof ApiConnectionError) return { message: error.message }
  if (!(error instanceof ApiProblemError)) return { message: GENERIC_ERROR_MESSAGE }

  switch (error.status) {
    case 400: {
      if (/outside the hours the specialist attends/i.test(error.detail ?? '')) {
        return { message: 'No atiendes en ese horario. El bloqueo debe caer dentro de tu horario semanal.' }
      }
      if (/selected service/i.test(error.detail ?? '')) {
        return {
          message: 'Un servicio que marcaste no está disponible temporalmente. Revisa la lista y guarda de nuevo.',
          servicesOutdated: true,
        }
      }
      const rejected = /^(\w+) /.exec(error.detail ?? '')?.[1]
      const field = rejected && ERROR_FIELDS.includes(rejected) ? (rejected as ErrorField) : undefined
      return { message: 'Revisa los datos e inténtalo de nuevo.', field }
    }
    case 401:
      return { message: 'Tu sesión terminó. Inicia sesión de nuevo.', sessionExpired: true }
    case 403:
      return { message: 'No tienes permiso para realizar esta acción.' }
    case 404:
      return { message: 'No encontramos la información. Actualiza la lista e inténtalo de nuevo.' }
    case 409:
      if (/schedule slots overlap/i.test(error.detail ?? '')) {
        return { message: 'Hay tramos que se cruzan en el mismo día. Ajusta las horas e inténtalo de nuevo.' }
      }
      if (/overlaps an active block/i.test(error.detail ?? '')) {
        return { message: 'Ese rango se cruza con otro bloqueo activo.' }
      }
      if (/license number/i.test(error.detail ?? '')) {
        return { message: 'Ese número de licencia ya pertenece a otro especialista.', field: 'professionalLicenseNumber' }
      }
      return { message: 'Ya existe un perfil registrado para esta cuenta.' }
    case 503:
      return { message: 'El directorio de especialistas no está disponible en este momento. Inténtalo de nuevo más tarde.' }
    default:
      return { message: GENERIC_ERROR_MESSAGE }
  }
}
