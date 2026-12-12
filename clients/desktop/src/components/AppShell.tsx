import { useState } from 'react'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import type { StaffSignInResponse } from '../types/staff'
import { getNavigation } from '../utils/navigation'
import { getRoleDetails } from '../utils/roles'
import SignOutButton from './SignOutButton'

interface AppShellProps {
  session: StaffSignInResponse
}

/** Full-width frame of every signed-in page: sidebar navigation by role, a top bar with the account, and content. */
export default function AppShell({ session }: AppShellProps) {
  const navigate = useNavigate()
  const [signOutError, setSignOutError] = useState<string | null>(null)
  const { roleDisplay } = getRoleDetails(session.role)

  return (
    <div className="shell">
      <aside className="shell-sidebar">
        <div className="shell-brand">
          <span className="brand-badge" aria-hidden="true">
            F
          </span>
          <span className="brand">FORAF-DATE</span>
        </div>
        <nav aria-label="Navegación principal">
          <ul className="shell-nav">
            {getNavigation(session.role).map((item) => (
              <li key={item.to}>
                <NavLink to={item.to} className={({ isActive }) => (isActive ? 'shell-nav-link active' : 'shell-nav-link')}>
                  {item.label}
                </NavLink>
              </li>
            ))}
          </ul>
        </nav>
        <p className="shell-sidebar-footer">Portal de personal</p>
      </aside>

      <div className="shell-main">
        <header className="shell-topbar">
          <div className="shell-account">
            <span className="shell-account-name">{session.name}</span>
            <span className="shell-account-role">{roleDisplay}</span>
          </div>
          <SignOutButton
            onError={setSignOutError}
            onSignedOut={() => navigate('/iniciar-sesion', { replace: true })}
          />
        </header>
        {signOutError && (
          <p className="form-error shell-alert" role="alert">
            {signOutError}
          </p>
        )}
        <main className="shell-content">
          <Outlet context={session} />
        </main>
      </div>
    </div>
  )
}
