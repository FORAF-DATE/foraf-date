import { useCallback, useEffect, useRef, useState } from 'react'
import { useApiError } from './useApiError'

type RemoteState<T> =
  | { status: 'loading' }
  | { status: 'ready'; data: T }
  | { status: 'error'; message: string }

/**
 * Reads data when the screen opens or `deps` change, reads it again without hiding what is shown when `liveVersion`
 * changes (something changed on another screen), and lets the caller retry after a failure or update what it shows.
 */
export function useRemoteData<T>(read: () => Promise<T>, deps: readonly unknown[] = [], liveVersion = 0) {
  const describeError = useApiError()
  const [state, setState] = useState<RemoteState<T>>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const readRef = useRef(read)
  readRef.current = read

  useEffect(() => {
    let active = true
    setState({ status: 'loading' })
    readRef.current()
      .then((data) => { if (active) setState({ status: 'ready', data }) })
      .catch((error: unknown) => { if (active) setState({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [attempt, describeError, ...deps])

  useEffect(() => {
    if (liveVersion === 0) return
    let active = true
    readRef.current()
      .then((data) => { if (active) setState({ status: 'ready', data }) })
      .catch((error: unknown) => { if (active) describeError(error) })
    return () => { active = false }
  }, [liveVersion, describeError, ...deps])

  const reload = useCallback(() => setAttempt((value) => value + 1), [])
  const update = useCallback((change: (data: T) => T) => {
    setState((current) => (current.status === 'ready' ? { status: 'ready', data: change(current.data) } : current))
  }, [])

  return { state, reload, update }
}
