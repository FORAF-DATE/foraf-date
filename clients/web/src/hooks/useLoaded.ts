import { useEffect, useRef, useState } from 'react'
import { BookingError, bookingMessage } from '../utils/bookingError'

/**
 * Loads data every time `key` changes, and on `reload`, which keeps the current data on screen meanwhile. A `null`
 * key loads nothing.
 */
export function useLoaded<T>(key: string | null, load: () => Promise<T>, onSessionLost: () => void) {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  const loadRef = useRef(load)
  const onSessionLostRef = useRef(onSessionLost)
  const shownKey = useRef<string | null>(null)
  loadRef.current = load
  onSessionLostRef.current = onSessionLost

  useEffect(() => {
    let active = true
    if (shownKey.current !== key) setData(null)
    shownKey.current = key
    setError('')
    if (key === null) return undefined
    loadRef.current().then((loaded) => {
      if (active) setData(loaded)
    }).catch((failure: unknown) => {
      if (!active) return
      if (failure instanceof BookingError && failure.status === 401) onSessionLostRef.current()
      else setError(bookingMessage(failure, 'load'))
    })
    return () => { active = false }
  }, [key, attempt])

  return { data, error, reload: () => setAttempt((value) => value + 1) }
}
