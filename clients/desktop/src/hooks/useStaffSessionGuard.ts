import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../config/paths'
import { getCurrentStaff, signOut } from '../services/authService'
import { followSession } from '../services/liveUpdates'
import type { StaffSignInResponse } from '../types/staff'
import { ApiRequestError } from '../utils/errors'

/** Shown on the sign-in screen when the server closed the session while the person was inside. */
const SESSION_ENDED_MESSAGE =
  'Tu sesión se cerró porque tu acceso fue desactivado o venció. Si no lo esperabas, comunícate con el administrador.'

const sessionIsOver = (error: unknown) => error instanceof ApiRequestError && error.code.startsWith('SESSION_')

/** Loads the staff session once and watches it; without a session it sends the user to sign in. */
export function useStaffSessionGuard() {
  const navigate = useNavigate()
  const [session, setSession] = useState<StaffSignInResponse>()
  const [error, setError] = useState<string>()
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    getCurrentStaff().then((identity) => {
      if (active) setSession(identity)
    }).catch((failure: unknown) => {
      if (!active) return
      if (sessionIsOver(failure)) {
        navigate(PATHS.signIn, { replace: true })
      } else {
        setError('No pudimos cargar tu cuenta. Inténtalo de nuevo.')
      }
    })
    return () => { active = false }
  }, [attempt, navigate])

  // The server announces when the session ends (an administrator disabled the account, or it expired): leave at once.
  // The stream also asks to check again after a reconnection, so the session itself decides whether to sign out.
  useEffect(() => {
    if (!session) return undefined
    return followSession(() => {
      getCurrentStaff().catch((failure: unknown) => {
        if (sessionIsOver(failure)) {
          // Answering 401 also drops the stale cookie from the local session.
          void signOut().catch(() => undefined)
          navigate(PATHS.signIn, { replace: true, state: { message: SESSION_ENDED_MESSAGE } })
        }
      })
    })
  }, [session, navigate])

  return {
    session,
    error,
    retry: () => {
      setError(undefined)
      setAttempt((value) => value + 1)
    },
  }
}
