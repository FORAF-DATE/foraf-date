import { ApiProblemError } from '../services/apiClient'
import { ApiConnectionError } from '../services/staffApi'

export type ServiceField = 'code' | 'name' | 'description' | 'durationMinutes' | 'price' | 'specialtyId'

export interface DescribedError {
  message: string
  /** Set when the problem belongs to one form field, so it can be shown next to it. */
  field?: ServiceField
  /** True when the session ended and the user must sign in again. */
  sessionExpired?: boolean
}

export const GENERIC_ERROR_MESSAGE = 'No pudimos completar la operación. Inténtalo de nuevo.'

const FIELD_LABELS: Record<string, ServiceField> = {
  code: 'code',
  name: 'name',
  description: 'description',
  durationMinutes: 'durationMinutes',
  price: 'price',
  specialtyId: 'specialtyId',
}

/** Turns an error of a catalog call into the Spanish message shown to the user. */
export function describeApiError(error: unknown): DescribedError {
  if (error instanceof ApiConnectionError) return { message: error.message }
  if (!(error instanceof ApiProblemError)) return { message: GENERIC_ERROR_MESSAGE }

  switch (error.status) {
    case 400: {
      const field = /^(\w+) /.exec(error.detail ?? '')?.[1]
      return { message: 'Revisa los datos e inténtalo de nuevo.', field: field ? FIELD_LABELS[field] : undefined }
    }
    case 401:
      return { message: 'Tu sesión terminó. Inicia sesión de nuevo.', sessionExpired: true }
    case 403:
      return { message: 'No tienes permiso para realizar esta acción.' }
    case 404:
      return { message: 'No encontramos el servicio. Actualiza la lista e inténtalo de nuevo.' }
    case 409: {
      const duplicated = /with (code|name) /.exec(error.detail ?? '')?.[1]
      if (duplicated === 'code') return { message: 'Ya existe un servicio con ese código.', field: 'code' }
      if (duplicated === 'name') return { message: 'Ya existe un servicio con ese nombre.', field: 'name' }
      return { message: 'Ya existe un servicio con esos datos.' }
    }
    case 503:
      return { message: 'El directorio de especialistas no está disponible en este momento. Inténtalo de nuevo más tarde.' }
    default:
      return { message: GENERIC_ERROR_MESSAGE }
  }
}
