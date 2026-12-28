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

/** An error response of a microservice (RFC 7807 `ProblemDetail`). */
export class ApiProblemError extends Error {
  readonly status: number
  readonly detail: string | undefined
  /** The error code of MS-Auth, which answers with `{ code, field }` instead of a problem detail. */
  readonly code: string | undefined

  constructor(status: number, detail?: string, code?: string) {
    super(detail ?? code ?? `HTTP ${status}`)
    this.name = 'ApiProblemError'
    this.status = status
    this.detail = detail
    this.code = code
  }
}
