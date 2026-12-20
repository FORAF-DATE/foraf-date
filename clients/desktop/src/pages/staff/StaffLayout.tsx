import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AppShell from '../../components/AppShell'
import AuthCard from '../../components/AuthCard'
import { followSession } from '../../services/agendaStream'
import { ApiRequestError, getCurrentStaff, signOut } from '../../services/staffApi'
import type { StaffSignInResponse } from '../../types/staff'

/** Shown on the sign-in screen when the server closed the session while the person was inside. */
export const SESSION_ENDED_MESSAGE =
  'Tu sesión se cerró porque tu acceso fue desactivado o venció. Si no lo esperabas, comunícate con el administrador.'

/** Loads the staff session once and frames every signed-in page; without a session it sends the user to sign in. */
export default function StaffLayout() {
  const navigate = useNavigate()
  const [session, setSession] = useState<StaffSignInResponse>()
  const [sessionError, setSessionError] = useState<string>()
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    getCurrentStaff().then((identity) => {
      if (active) setSession(identity)
    }).catch((error: unknown) => {
      if (!active) return
      if (error instanceof ApiRequestError && error.code.startsWith('SESSION_')) {
        navigate('/iniciar-sesion', { replace: true })
      } else {
        setSessionError('No pudimos cargar tu cuenta. Inténtalo de nuevo.')
      }
    })
    return () => { active = false }
  }, [attempt, navigate])

  // The server announces when the session ends (an administrator disabled the account, or it expired): leave at once.
  // The stream also asks to check again after a reconnection, so the session itself decides whether to sign out.
  useEffect(() => {
    if (!session) return undefined
    return followSession(() => {
      getCurrentStaff().catch((error: unknown) => {
        if (error instanceof ApiRequestError && error.code.startsWith('SESSION_')) {
          // Answering 401 also drops the stale cookie from the local session.
          void signOut().catch(() => undefined)
          navigate('/iniciar-sesion', { replace: true, state: { message: SESSION_ENDED_MESSAGE } })
        }
      })
    })
  }, [session, navigate])

  if (!session) {
    return (
      <main className="page">
        <AuthCard className="card-dashboard">
          {sessionError ? (
            <>
              <p role="alert">{sessionError}</p>
              <button type="button" onClick={() => { setSessionError(undefined); setAttempt(attempt + 1) }}>Reintentar</button>
            </>
          ) : <p role="status">Cargando tu cuenta…</p>}
        </AuthCard>
      </main>
    )
  }

  return <AppShell session={session} />
}
