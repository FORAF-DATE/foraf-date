import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AuthCard from '../../components/AuthCard'
import SignOutButton from '../../components/SignOutButton'
import { ApiRequestError, getCurrentStaff } from '../../services/staffApi'
import type { StaffSignInResponse } from '../../types/staff'
import { getRoleDetails } from '../../utils/roles'

export default function StaffDashboardPage() {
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
  const [signOutError, setSignOutError] = useState<string | null>(null)

  if (!session) {
    return (
      <AuthCard className="card-dashboard">
        {sessionError ? (
          <>
            <p role="alert">{sessionError}</p>
            <button type="button" onClick={() => { setSessionError(undefined); setAttempt(attempt + 1) }}>Reintentar</button>
          </>
        ) : <p role="status">Cargando tu cuenta…</p>}
      </AuthCard>
    )
  }

  const { title, roleDisplay } = getRoleDetails(session.role)

  return (
    <AuthCard className="card-dashboard">
      <h1>{title}</h1>
      <p className="subtitle">Sesión de personal activa.</p>

      {signOutError && (
        <p className="form-error" role="alert">
          {signOutError}
        </p>
      )}

      <div className="staff-panel-box">
        <div className="meta-group">
          <div className="meta-label">NOMBRE</div>
          <div className="meta-value-name" data-testid="staff-name">
            {session.name}
          </div>
        </div>

        <div className="meta-group">
          <div className="meta-label">USUARIO</div>
          <div className="meta-value-username" data-testid="staff-username">
            {session.username}
          </div>
          <div className="meta-value-role" data-testid="staff-role">
            ROL · {roleDisplay}
          </div>
        </div>
      </div>

      <SignOutButton
        onError={setSignOutError}
        onSignedOut={() => navigate('/iniciar-sesion', { replace: true })}
      />
    </AuthCard>
  )
}
