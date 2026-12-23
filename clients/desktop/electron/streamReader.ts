/** What the renderer learns about a live stream: it opened, its data changed, or it ended (with the HTTP status if refused). */
export type AgendaStreamMessage = { type: 'open' } | { type: 'update' } | { type: 'closed'; status?: number }

/** The stream of the catalog: standard price and services (MS-Service-Catalog); any other target is an agenda of MS-MedicalProfessionals. */
export const PRICE_STREAM = 'price'
/** The stream of MS-Auth that announces the end of the signed-in session: its only event is `session-ended`. */
export const SESSION_STREAM = 'session'

/** The server sends a heartbeat every 25 s, so a longer silence means the connection is dead. */
export const IDLE_TIMEOUT_MS = 60000

const EVENT_LINE = /^event: ?((agenda|price|service)-update|session-ended)$/m
const UUID = /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/

export function isSpecialistId(value: unknown): value is string {
  return typeof value === 'string' && UUID.test(value)
}

/** Reads a `text/event-stream` response until it ends, fails or stays silent too long; `abort` cancels the request. */
export async function readAgendaStream(
  response: Response,
  onMessage: (message: AgendaStreamMessage) => void,
  abort: () => void,
): Promise<void> {
  if (!response.ok || !response.body) {
    onMessage({ type: 'closed', status: response.status })
    return
  }
  onMessage({ type: 'open' })
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let pending = ''
  let idle = setTimeout(abort, IDLE_TIMEOUT_MS)
  try {
    for (;;) {
      const { done, value } = await reader.read()
      if (done) break
      clearTimeout(idle)
      idle = setTimeout(abort, IDLE_TIMEOUT_MS)
      pending += decoder.decode(value, { stream: true }).replace(/\r/g, '')
      const events = pending.split('\n\n')
      pending = events.pop() ?? ''
      events.filter((event) => EVENT_LINE.test(event)).forEach(() => onMessage({ type: 'update' }))
    }
  } catch {
    // An aborted or dropped connection ends the stream like a server close.
  } finally {
    clearTimeout(idle)
  }
  onMessage({ type: 'closed' })
}
