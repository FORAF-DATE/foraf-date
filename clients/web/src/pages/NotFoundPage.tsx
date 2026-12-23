import { Link } from 'react-router-dom'
import { PATHS } from '../config/paths'
import AuthCard from '../components/layout/AuthCard'

/** Shown for a path that does not exist, with or without a session. */
export default function NotFoundPage() {
  return (
    <AuthCard>
      <h1>No encontramos esta página</h1>
      <p className="subtitle">La dirección no existe o ya no está disponible.</p>
      <Link to={PATHS.home} className="footer-note">
        Ir al inicio
      </Link>
    </AuthCard>
  )
}
