import AuthCard from '../../components/layout/AuthCard'
import RoleAccessPanel from '../../components/layout/RoleAccessPanel'
import LoadError from '../../components/ui/LoadError'
import StaffSignInForm from '../../components/ui/StaffSignInForm'
import { useStaffSignIn } from '../../hooks/useStaffSignIn'

export default function StaffSignInPage() {
  const signIn = useStaffSignIn()

  return (
    <div className="desktop-auth-container">
      <AuthCard className="card-login">
        <h1>Acceso del personal</h1>
        <p className="subtitle">Usa tu cuenta institucional.</p>

        {signIn.formError && (
          <LoadError message={signIn.formError} onRetry={signIn.connectionFailed ? signIn.retry : undefined} />
        )}

        <StaffSignInForm values={signIn.values} errors={signIn.fieldErrors} isSubmitting={signIn.isSubmitting}
          onChange={signIn.change} onSubmit={signIn.submit} />
      </AuthCard>

      <RoleAccessPanel />
    </div>
  )
}
