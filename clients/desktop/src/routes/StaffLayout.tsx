import { useNavigate } from 'react-router-dom'
import AppShell from '../components/layout/AppShell'
import AuthCard from '../components/layout/AuthCard'
import SessionLoading from '../components/ui/SessionLoading'
import { PATHS } from '../config/paths'
import { useSignOut } from '../hooks/useSignOut'
import { useStaffSessionGuard } from '../hooks/useStaffSessionGuard'

/** Frames every signed-in page, once the session is known. */
export default function StaffLayout() {
  const { session, error, retry } = useStaffSessionGuard()
  const navigate = useNavigate()
  const account = useSignOut(() => navigate(PATHS.signIn, { replace: true }))

  if (!session) {
    return (
      <main className="page">
        <AuthCard className="card-dashboard">
          <SessionLoading error={error} onRetry={retry} />
        </AuthCard>
      </main>
    )
  }

  return (
    <AppShell session={session} isSigningOut={account.isSigningOut} signOutError={account.error}
      onSignOut={() => void account.signOut()} />
  )
}
