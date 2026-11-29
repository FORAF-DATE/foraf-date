import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AuthCard from '../../components/AuthCard'
import SignOutButton from '../../components/SignOutButton'
import { getStaffSession } from '../../services/session'
import { getRoleDetails } from '../../utils/roles'

export default function StaffDashboardPage() {
  const navigate = useNavigate()
  const session = getStaffSession()
  const [signOutError, setSignOutError] = useState<string | null>(null)

  if (!session || !session.token) {
    navigate('/iniciar-sesion', { replace: true })
    return null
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
