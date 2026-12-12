import { useStaffSession } from '../../hooks/useStaffSession'
import { getRoleDetails } from '../../utils/roles'

export default function StaffDashboardPage() {
  const session = useStaffSession()
  const { title, roleDisplay } = getRoleDetails(session.role)

  return (
    <section className="content-card content-card-narrow">
      <h1>{title}</h1>
      <p className="subtitle">Sesión de personal activa.</p>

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
    </section>
  )
}
