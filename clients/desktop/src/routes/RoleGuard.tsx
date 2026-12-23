import { Link, Outlet } from 'react-router-dom'
import { PATHS } from '../config/paths'
import { useStaffSession } from '../hooks/useStaffSession'

interface RoleGuardProps {
  allows: (role: string) => boolean
  title: string
  /** Who may use the section, e.g. "Solo está disponible para administración." */
  detail: string
}

/** Opens the section to the roles that may use it and shows a "no access" notice to everyone else. */
export default function RoleGuard({ allows, title, detail }: RoleGuardProps) {
  const session = useStaffSession()
  if (allows(session.role)) return <Outlet context={session} />
  return (
    <section className="content-card content-card-narrow">
      <h1>{title}</h1>
      <p className="form-error" role="alert">No tienes acceso a esta sección. {detail}</p>
      <Link className="btn btn-secondary" to={PATHS.panel}>Volver al inicio</Link>
    </section>
  )
}
