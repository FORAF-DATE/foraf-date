import { useCallback, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AuthCard from '../../components/AuthCard/AuthCard'
import FormError from '../../components/FormError/FormError'
import SidebarLink from './components/SidebarLink'
import SignOutButton from '../../components/SignOutButton/SignOutButton'
import { useCurrentPatient } from '../../hooks/useCurrentPatient'
import PatientProfileSection from './components/PatientProfileSection'

type Section = 'home' | 'profile'

export default function WelcomePage() {
  const navigate = useNavigate()
  const { username, error, isLoading, reload } = useCurrentPatient()
  const [signOutError, setSignOutError] = useState<string | null>(null)
  const [activeSection, setActiveSection] = useState<Section>('home')
  const [profileFormOpen, setProfileFormOpen] = useState(false)
  const handleProfileSessionLost = useCallback(() => {
    navigate('/iniciar-sesion', { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }, [navigate])

  function goTo(section: Section) {
    if (section === 'home') setProfileFormOpen(false)
    setActiveSection(section)
  }

  const signOutButton = (
    <SignOutButton
      onError={setSignOutError}
      onSignedOut={() => navigate('/iniciar-sesion', { replace: true })}
    />
  )

  if (isLoading) {
    return (
      <AuthCard wide fullPage>
        <h1>Bienvenida</h1>
        <p className="subtitle">Cargando tu cuenta…</p>
      </AuthCard>
    )
  }

  if (!username) {
    return (
      <AuthCard wide fullPage>
        <h1>Bienvenido/a</h1>
        <p className="subtitle">No pudimos cargar tu cuenta.</p>
        <div className="form-error" role="alert">
          {error}
        </div>
        {signOutError && (
          <div className="form-error" role="alert">
            {signOutError}
          </div>
        )}
        <div className="button-row">
          <button
            type="button"
            onClick={() => {
              setSignOutError(null)
              reload()
            }}
          >
            Reintentar
          </button>
          {signOutButton}
        </div>
      </AuthCard>
    )
  }

  return (
    <AuthCard wide fullPage>
      <div className="patient-dashboard">
        <aside className="patient-sidebar" aria-label="Menú del paciente">
          <div className="patient-sidebar-account">
            <span className="patient-avatar" aria-hidden="true">{username.slice(0, 1).toUpperCase()}</span>
            <div>
              <strong>Paciente</strong>
              <span>{username}</span>
            </div>
          </div>
          <nav className="patient-sidebar-nav">
            <SidebarLink
              active={activeSection === 'home'}
              onClick={() => goTo('home')}
              icon={<path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z" />}
            >
              Inicio
            </SidebarLink>
            <SidebarLink
              active={activeSection === 'profile'}
              onClick={() => goTo('profile')}
              icon={<><circle cx="12" cy="8" r="3.5" /><path d="M5 20c0-3.6 3.1-6 7-6s7 2.4 7 6" /></>}
            >
              Mis datos
            </SidebarLink>
          </nav>
          <div className="patient-sidebar-footer">
            <FormError message={signOutError} />
            {signOutButton}
          </div>
        </aside>

        <main className="patient-main">
          {activeSection === 'profile' ? (
            <>
              <header className="patient-section-header">
                <h1>Mis datos</h1>
                <p className="subtitle">Administra tus datos personales y de contacto.</p>
              </header>
              <PatientProfileSection open={profileFormOpen}
                onOpenChange={setProfileFormOpen} onSessionLost={handleProfileSessionLost} />
            </>
          ) : (
            <header className="patient-welcome">
              <h1>Bienvenido/a</h1>
            </header>
          )}
        </main>
      </div>
    </AuthCard>
  )
}
