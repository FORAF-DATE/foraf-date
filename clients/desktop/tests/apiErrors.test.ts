import { describe, expect, it } from 'vitest'
import { ApiProblemError } from '../src/services/apiClient'
import { ApiConnectionError, ApiRequestError, CONNECTION_ERROR_MESSAGE } from '../src/services/staffApi'
import { GENERIC_ERROR_MESSAGE, describeApiError } from '../src/utils/apiErrors'

describe('Mensajes de error del catálogo (SRVC-FE-01)', () => {
  it('describe un fallo de conexión con el mensaje común', () => {
    expect(describeApiError(new ApiConnectionError())).toEqual({ message: CONNECTION_ERROR_MESSAGE })
  })

  it('asocia un 400 de validación del precio al campo del precio', () => {
    const described = describeApiError(new ApiProblemError(400, 'price must not be null'))
    expect(described.message).toBe('Revisa los datos e inténtalo de nuevo.')
    expect(described.field).toBe('price')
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
      .toBe('No encontramos la información. Actualiza la lista e inténtalo de nuevo.')
  })

  it('asocia un 400 de un campo del perfil a ese campo', () => {
    expect(describeApiError(new ApiProblemError(400, 'fullName must not be blank')).field).toBe('fullName')
    expect(describeApiError(new ApiProblemError(400, 'specialtyIds must not be empty')).field).toBe('specialtyIds')
  })

  it('distingue la licencia duplicada de un segundo perfil en un 409', () => {
    expect(describeApiError(new ApiProblemError(409, 'Professional license number MSP-1 already belongs to another specialist'))).toEqual({
      message: 'Ese número de licencia ya pertenece a otro especialista.',
      field: 'professionalLicenseNumber',
    })
    expect(describeApiError(new ApiProblemError(409, 'A specialist is already registered for auth user 1')).message)
      .toBe('Ya existe un perfil registrado para esta cuenta.')
  })

  it('explica los cruces de tramos y de bloqueos en un 409', () => {
    expect(describeApiError(new ApiProblemError(409, 'Schedule slots overlap on day 1 around 08:00-12:00')).message)
      .toBe('Hay tramos que se cruzan en el mismo día. Ajusta las horas e inténtalo de nuevo.')
    expect(describeApiError(new ApiProblemError(409, 'The time range overlaps an active block of specialist x')).message)
      .toBe('Ese rango se cruza con otro bloqueo activo.')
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
