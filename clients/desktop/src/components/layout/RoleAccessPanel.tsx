import { STAFF_ROLES, getRoleDetails } from '../../utils/roles'

export default function RoleAccessPanel() {
  return (
    <aside className="role-guide-card">
      <div>
        <h2>Acceso por rol</h2>

        <div className="role-cards-list">
          {STAFF_ROLES.map((role) => {
            const { title, roleDisplay } = getRoleDetails(role)
            return (
              <div key={role} className="role-card-item">
                <div className="role-card-item-title">{title}</div>
                <div className="role-card-item-badge">{roleDisplay}</div>
              </div>
            )
          })}
        </div>
      </div>

      <p className="role-guide-footer">La cuenta del personal se habilita previamente.</p>
    </aside>
  )
}
