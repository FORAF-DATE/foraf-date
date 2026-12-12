import { describe, expect, it } from 'vitest'
import { ApiProblemError } from '../src/services/apiClient'
import { ApiConnectionError, ApiRequestError, CONNECTION_ERROR_MESSAGE } from '../src/services/staffApi'
import { GENERIC_ERROR_MESSAGE, describeApiError } from '../src/utils/apiErrors'

describe('Mensajes de error del catálogo (SRVC-FE-01)', () => {
  it('describe un fallo de conexión con el mensaje común', () => {
    expect(describeApiError(new ApiConnectionError())).toEqual({ message: CONNECTION_ERROR_MESSAGE })
  })

  it('asocia un 400 de validación al campo indicado por el servidor', () => {
    const described = describeApiError(new ApiProblemError(400, 'durationMinutes must not be null; name must not be blank'))
    expect(described.message).toBe('Revisa los datos e inténtalo de nuevo.')
    expect(described.field).toBe('durationMinutes')
  })

  it('muestra un 400 sin campo conocido como error del formulario', () => {
    const described = describeApiError(new ApiProblemError(400, 'Request is malformed or contains an invalid value'))
    expect(described.message).toBe('Revisa los datos e inténtalo de nuevo.')
    expect(described.field).toBeUndefined()
  })

  it('marca la sesión vencida con un 401', () => {
    expect(describeApiError(new ApiProblemError(401))).toEqual({
      message: 'Tu sesión terminó. Inicia sesión de nuevo.',
      sessionExpired: true,
    })
  })

  it('explica el 403 y el 404', () => {
    expect(describeApiError(new ApiProblemError(403)).message).toBe('No tienes permiso para realizar esta acción.')
    expect(describeApiError(new ApiProblemError(404)).message)
      .toBe('No encontramos el servicio. Actualiza la lista e inténtalo de nuevo.')
  })

  it('distingue el código y el nombre duplicados en un 409', () => {
    expect(describeApiError(new ApiProblemError(409, "A service with code 'OCT' already exists"))).toEqual({
      message: 'Ya existe un servicio con ese código.',
      field: 'code',
    })
    expect(describeApiError(new ApiProblemError(409, "A service with name 'OCT' already exists"))).toEqual({
      message: 'Ya existe un servicio con ese nombre.',
      field: 'name',
    })
    expect(describeApiError(new ApiProblemError(409)).message).toBe('Ya existe un servicio con esos datos.')
  })

  it('explica que el directorio de especialistas no está disponible con un 503', () => {
    expect(describeApiError(new ApiProblemError(503)).message).toContain('directorio de especialistas no está disponible')
  })

  it('usa el mensaje genérico para otros estados y errores inesperados', () => {
    expect(describeApiError(new ApiProblemError(500)).message).toBe(GENERIC_ERROR_MESSAGE)
    expect(describeApiError(new ApiRequestError('MALFORMED_REQUEST')).message).toBe(GENERIC_ERROR_MESSAGE)
    expect(describeApiError('boom').message).toBe(GENERIC_ERROR_MESSAGE)
  })
})
