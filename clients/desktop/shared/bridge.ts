/** The contract of the preload bridge: what the renderer asks the Electron main process and what it gets back. */

/** Microservices the renderer may reach through the main process. */
export type ApiService = 'auth' | 'catalog' | 'medp' | 'appointments' | 'payments' | 'records' | 'orders'

export type ApiMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

/** A call to a microservice; `path` is relative to the API base, for example `services/{id}/status`. */
export interface ApiRequest {
  service: ApiService
  method: ApiMethod
  path: string
  body?: unknown
  /** Sent as `Idempotency-Key`, so a repeated request has no second effect. */
  idempotencyKey?: string
}

export type NativeResponse = { status: number; body: string }

export type StaffOperation = 'login' | 'me' | 'logout'

export interface StaffSignInRequest {
  username: string
  password: string
}

/** What the renderer learns about a live stream: it opened, its data changed, or it ended (with the HTTP status if refused). */
export type AgendaStreamMessage = { type: 'open' } | { type: 'update' } | { type: 'closed'; status?: number }

/** The stream of the catalog: standard price and services (MS-Service-Catalog); any other target is an agenda of MS-MedicalProfessionals. */
export const PRICE_STREAM = 'price'
/** The stream of MS-Appointments that announces changes of the day board: its event is `board-changed`. */
export const BOARD_STREAM = 'board'
/** The stream of MS-Medical-Records that announces changes of records: its event is `records-changed`. */
export const RECORDS_STREAM = 'records'
/** The stream of MS-Clinical-Orders that announces changes of orders: its event is `orders-changed`. */
export const ORDERS_STREAM = 'orders'
/** The stream of MS-Auth that announces the end of the signed-in session: its only event is `session-ended`. */
export const SESSION_STREAM = 'session'

/** The objects the preload script exposes on `window`. */
export interface StaffBridges {
  staffSession: { request: (operation: StaffOperation, body?: StaffSignInRequest) => Promise<NativeResponse> }
  staffApi: { request: (call: ApiRequest) => Promise<NativeResponse> }
  /** Opens a result file of an order in the system browser; the renderer never names the address. */
  staffFiles: { open: (orderId: string, fileId: string) => Promise<NativeResponse> }
  staffStream: {
    /** `target` is a stream name, a specialist id or null for every specialist; returns the function that closes it. */
    open: (target: string | null, listener: (message: AgendaStreamMessage) => void) => () => void
  }
}
