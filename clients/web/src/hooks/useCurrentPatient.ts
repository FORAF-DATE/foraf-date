import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../config/paths'
import { ApiConnectionError, ApiRequestError } from '../utils/apiErrors'
import { getCurrentPatient } from '../services/authService'

const LOAD_ERROR_MESSAGE = 'No pudimos cargar tu cuenta. Inténtalo de nuevo.'

/** Loads the signed-in patient; a missing or expired session sends them to the sign-in page. */
export function useCurrentPatient() {
  const navigate = useNavigate()
  // Moving between the sections of the dashboard changes `navigate`, and that must not load the account again.
  const navigateRef = useRef(navigate)
  navigateRef.current = navigate
  const [username, setUsername] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [isLoading, setIsLoading] = useState(true)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    setIsLoading(true)
    setError(null)

    getCurrentPatient()
      .then(({ username: currentUsername }) => {
        if (active) setUsername(currentUsername)
      })
      .catch((failure: unknown) => {
        if (!active) return
        if (failure instanceof ApiRequestError && failure.code === 'SESSION_REQUIRED') {
          navigateRef.current(PATHS.signIn, { replace: true })
        } else if (failure instanceof ApiRequestError
            && (failure.code === 'SESSION_EXPIRED' || failure.code === 'SESSION_INVALID')) {
          const message = failure.code === 'SESSION_EXPIRED' ? 'Tu sesión expiró. Ingresa de nuevo.' : LOAD_ERROR_MESSAGE
          navigateRef.current(PATHS.signIn, { replace: true, state: { message } })
        } else {
          setError(failure instanceof ApiConnectionError ? failure.message : LOAD_ERROR_MESSAGE)
        }
      })
      .finally(() => {
        if (active) setIsLoading(false)
      })

    return () => {
      active = false
    }
  }, [attempt])

  return { username, error, isLoading, reload: () => setAttempt((value) => value + 1) }
}
