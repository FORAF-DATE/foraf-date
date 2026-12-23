import { PRICE_STREAM, SESSION_STREAM, type AgendaStreamMessage } from '../../electron/streamReader'

declare global {
  interface Window {
    staffStream?: { open: (specialistId: string | null, listener: (message: AgendaStreamMessage) => void) => () => void }
  }
}

const RETRY_MIN_MS = 1000
const RETRY_MAX_MS = 30000

/**
 * Follows the changes of one specialist (or of all of them when the id is `null`) and calls `onChange` whenever the
 * data may have changed, reconnecting with a growing delay. Returns the function that closes the stream. Only the desktop app (Electron bridge) has live updates.
 *
 * With `refreshOnConnect`, the first connection also counts as a change, for data that was read before the stream
 * was listening.
 */
export function followAgenda(specialistId: string | null, onChange: () => void, refreshOnConnect = false): () => void {
  const bridge = window.staffStream
  if (!bridge) return () => {}
  let close = () => {}
  let retry: ReturnType<typeof setTimeout> | undefined
  let delay = RETRY_MIN_MS
  let reconnecting = false
  let stopped = false

  function connect() {
    close = bridge!.open(specialistId, (message) => {
      if (stopped) return
      if (message.type === 'update') {
        onChange()
        return
      }
      if (message.type === 'open') {
        delay = RETRY_MIN_MS
        // Changes made while disconnected were not announced.
        if (reconnecting || refreshOnConnect) onChange()
        reconnecting = false
        return
      }
      close()
      // Refused: the session ended or access was removed. Reloading reports it; retrying would not help.
      if (message.status === 401 || message.status === 403) {
        stopped = true
        onChange()
        return
      }
      reconnecting = true
      retry = setTimeout(connect, delay)
      delay = Math.min(delay * 2, RETRY_MAX_MS)
    })
  }

  connect()
  return () => {
    stopped = true
    clearTimeout(retry)
    close()
  }
}

/** Follows the standard price, which administration and reception share; same behaviour as `followAgenda`. */
export function followPrice(onChange: () => void): () => void {
  return followAgenda(PRICE_STREAM, onChange)
}

/**
 * Follows the signed-in session: `onChange` runs when the server says it ended and after every reconnection, so it
 * must check the session again before acting. Same behaviour as `followAgenda`.
 */
export function followSession(onChange: () => void): () => void {
  return followAgenda(SESSION_STREAM, onChange)
}
