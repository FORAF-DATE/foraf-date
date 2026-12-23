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

export class ApiConnectionError extends Error {
  constructor() {
    super(CONNECTION_ERROR_MESSAGE)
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
