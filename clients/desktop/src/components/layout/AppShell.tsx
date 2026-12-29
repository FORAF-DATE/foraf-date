import { NavLink, Outlet } from 'react-router-dom'
import PriceGate from '../../routes/PriceGate'
import type { StaffSignInResponse } from '../../types/staff'
import { getNavigation, getRoleDetails } from '../../utils/roles'
import SignOutButton from '../ui/SignOutButton'

/** Full-width frame of every signed-in page: sidebar navigation by role, a top bar with the account, and content. */
interface AppShellProps {
  session: StaffSignInResponse
  isSigningOut: boolean
  signOutError: string | null
  onSignOut: () => void
}

export default function AppShell({ session, isSigningOut, signOutError, onSignOut }: AppShellProps) {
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
            <span className="shell-account-role">{roleDisplay}</span>
          </div>
          <SignOutButton isSigningOut={isSigningOut} onClick={onSignOut} />
        </header>
        {signOutError && (
          <p className="form-error shell-alert" role="alert">
            {signOutError}
          </p>
        )}
        <main className="shell-content">
          <PriceGate role={session.role}>
            <Outlet context={session} />
          </PriceGate>
        </main>
      </div>
    </div>
  )
}
