export default function RoleAccessPanel() {
  return (
    <aside className="role-guide-card">
      <div>
        <h2>Acceso por rol</h2>

        <div className="role-cards-list">
          <div className="role-card-item">
            <div className="role-card-item-title">Administración</div>
            <div className="role-card-item-badge">Administrador</div>
          </div>

          <div className="role-card-item">
            <div className="role-card-item-title">Recepción</div>
            <div className="role-card-item-badge">Recepcionista</div>
          </div>

          <div className="role-card-item">
            <div className="role-card-item-title">Especialista</div>
            <div className="role-card-item-badge">Oftalmólogo</div>
          </div>
        </div>
      </div>

      <p className="role-guide-footer">La cuenta del personal se habilita previamente.</p>
    </aside>
  )
}
