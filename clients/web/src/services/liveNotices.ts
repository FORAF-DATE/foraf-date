/** Calls `onChange` on every live notice of `event`, and after a reconnection. */
export function watch(url: string, event: string, onChange: () => void): () => void {
  if (typeof EventSource === 'undefined') return () => undefined
  const stream = new EventSource(url, { withCredentials: true })
  let connected = false
  stream.addEventListener('open', () => {
    if (connected) onChange()
    connected = true
  })
  stream.addEventListener(event, onChange)
  return () => stream.close()
}
