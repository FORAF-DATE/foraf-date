/** Notices arriving within this time are answered once: one change may send one for every specialist. */
export const NOTICE_WINDOW_MS = 500

/** Calls `onChange` shortly after live notices of `event`, and after a reconnection. */
export function watch(url: string, event: string, onChange: () => void): () => void {
  if (typeof EventSource === 'undefined') return () => undefined
  const stream = new EventSource(url, { withCredentials: true })
  let connected = false
  let pending: ReturnType<typeof setTimeout> | undefined
  const notify = () => {
    pending ??= setTimeout(() => {
      pending = undefined
      onChange()
    }, NOTICE_WINDOW_MS)
  }
  stream.addEventListener('open', () => {
    if (connected) notify()
    connected = true
  })
  stream.addEventListener(event, notify)
  return () => {
    clearTimeout(pending)
    stream.close()
  }
}
