import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { signOut } from '../api'
import { clearStaffSession, getStaffSession } from '../session'

function getRoleDetails(role: string): { title: string; roleDisplay: string } {
  switch (role) {
    case 'ADMINISTRATOR':
      return { title: 'Administración', roleDisplay: 'Administrador' }
    case 'RECEPTIONIST':
      return { title: 'Recepción', roleDisplay: 'Recepcionista' }
    case 'OPHTHALMOLOGIST':
      return { title: 'Especialista', roleDisplay: 'Oftalmólogo' }
    default:
      return { title: 'Panel de Personal', roleDisplay: role }
  }
}

export default function StaffDashboardPage() {
  const navigate = useNavigate()
  const session = getStaffSession()
  const [isSigningOut, setIsSigningOut] = useState(false)
  const [signOutError, setSignOutError] = useState<string | null>(null)

  if (!session || !session.token) {
    navigate('/iniciar-sesion', { replace: true })
    return null
  }

  async function handleSignOut() {
    if (!session) return

    setIsSigningOut(true)
    setSignOutError(null)

    try {
      await signOut(session.token)
      clearStaffSession()
      navigate('/iniciar-sesion', { replace: true })
    } catch {
      setSignOutError('No pudimos cerrar la sesión. Inténtalo de nuevo.')
      setIsSigningOut(false)
    }
  }

  const { title, roleDisplay } = getRoleDetails(session.role)

  return (
    <section className="card card-dashboard">
      <header className="topbar">
        <span className="brand-badge" aria-hidden="true">
          F
        </span>
        <span className="brand">FORAF-DATE</span>
      </header>

      <div className="card-body">
        <div className="form-container">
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

          <button
            type="button"
            className="btn-signout"
            onClick={handleSignOut}
            disabled={isSigningOut}
          >
            {isSigningOut ? 'Cerrando sesión...' : 'Cerrar sesión'}
          </button>
        </div>
      </div>
    </section>
  )
}
