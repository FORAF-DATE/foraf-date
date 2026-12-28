export class ApiRequestError extends Error {
  readonly code: string
  readonly field?: string

  constructor(code: string, field?: string) {
    super(code)
    this.name = 'ApiRequestError'
    this.code = code
    this.field = field
  }
}

export const CONNECTION_ERROR_MESSAGE =
  'No pudimos conectar con FORAF-DATE. Revisa tu conexión e inténtalo de nuevo.'

export const BUSY_MESSAGE =
  'Hay demasiadas solicitudes en este momento. Espera unos segundos e inténtalo de nuevo.'
export const UNAVAILABLE_MESSAGE = 'El servicio no está disponible temporalmente. Inténtalo en unos minutos.'

/** The code of a refusal whose answer carries none, such as one from the gateway. */
export function codeForStatus(status: number): string {
  if (status === 429) return 'TOO_MANY_REQUESTS'
  return status >= 500 ? 'SERVICE_UNAVAILABLE' : 'MALFORMED_REQUEST'
}

export class ApiConnectionError extends Error {
  constructor(message = CONNECTION_ERROR_MESSAGE) {
    super(message)
    this.name = 'ApiConnectionError'
  }
}
