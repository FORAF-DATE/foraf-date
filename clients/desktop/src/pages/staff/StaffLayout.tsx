import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AppShell from '../../components/AppShell'
import AuthCard from '../../components/AuthCard'
import { ApiRequestError, getCurrentStaff } from '../../services/staffApi'
import type { StaffSignInResponse } from '../../types/staff'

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
