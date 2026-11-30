import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AuthCard from '../../components/AuthCard'
import SignOutButton from '../../components/SignOutButton'
import {
  ApiConnectionError,
  ApiRequestError,
  getCurrentPatient,
} from '../../services/authApi'
import { clearToken, getToken } from '../../services/session'
import PatientProfileCompletion from './PatientProfileCompletion'

const SESSION_ERROR_CODES = ['SESSION_EXPIRED', 'SESSION_INVALID', 'SESSION_REQUIRED']

export default function WelcomePage() {
  const navigate = useNavigate()
  const [username, setUsername] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [isLoading, setIsLoading] = useState(true)
  const [signOutError, setSignOutError] = useState<string | null>(null)
  const [attempt, setAttempt] = useState(0)
  const [activeSection, setActiveSection] = useState<'home' | 'profile'>('home')
  const [profileFormOpen, setProfileFormOpen] = useState(false)
  const token = getToken()
  const handleProfileSessionLost = useCallback(() => {
    clearToken()
    navigate('/iniciar-sesion', { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }, [navigate])

  useEffect(() => {
    const token = getToken()
    if (!token) {
      navigate('/iniciar-sesion', { replace: true })
      return
    }

    let active = true
    setIsLoading(true)
    setError(null)

    getCurrentPatient(token)
      .then(({ username: currentUsername }) => {
        if (active) {
          setUsername(currentUsername)
        }
      })
      .catch((error: unknown) => {
        if (!active) {
          return
        }

        if (error instanceof ApiRequestError && SESSION_ERROR_CODES.includes(error.code)) {
          clearToken()
          const message =
            error.code === 'SESSION_EXPIRED'
              ? 'Tu sesión expiró. Ingresa de nuevo.'
              : 'No pudimos cargar tu cuenta. Inténtalo de nuevo.'
          navigate('/iniciar-sesion', { replace: true, state: { message } })
          return
        }

        setError(
          error instanceof ApiConnectionError
            ? error.message
            : 'No pudimos cargar tu cuenta. Inténtalo de nuevo.',
        )
      })
      .finally(() => {
        if (active) {
          setIsLoading(false)
        }
      })

    return () => {
      active = false
    }
  }, [attempt, navigate])

  let dashboardSection = (
    <header className="patient-welcome">
      <h1>Bienvenido/a</h1>
    </header>
  )
  if (activeSection === 'profile') {
    dashboardSection = (
      <>
        <header className="patient-section-header">
          <h1>Mis datos</h1>
          <p className="subtitle">Administra tus datos personales y de contacto.</p>
        </header>
        {token && <PatientProfileCompletion token={token} open={profileFormOpen}
          onOpenChange={setProfileFormOpen} onSessionLost={handleProfileSessionLost} />}
      </>
    )
  }

  let pageContent = (
    <>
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
            setAttempt((value) => value + 1)
          }}
        >
          Reintentar
        </button>
        <SignOutButton
          onError={setSignOutError}
          onSignedOut={() => navigate('/iniciar-sesion', { replace: true })}
        />
      </div>
    </>
  )

  if (username) {
    pageContent = (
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
              <button
                type="button"
                className={`patient-sidebar-link${activeSection === 'home' ? ' is-active' : ''}`}
                aria-current={activeSection === 'home' ? 'page' : undefined}
                onClick={() => {
                  setProfileFormOpen(false)
                  setActiveSection('home')
                }}
              >
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z" />
                </svg>
                Inicio
              </button>
              <button
                type="button"
                className={`patient-sidebar-link${activeSection === 'profile' ? ' is-active' : ''}`}
                aria-current={activeSection === 'profile' ? 'page' : undefined}
                onClick={() => setActiveSection('profile')}
              >
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <circle cx="12" cy="8" r="3.5" />
                  <path d="M5 20c0-3.6 3.1-6 7-6s7 2.4 7 6" />
                </svg>
                Mis datos
              </button>
            </nav>
            <div className="patient-sidebar-footer">
              {signOutError && <p className="form-error" role="alert">{signOutError}</p>}
              <SignOutButton
                onError={setSignOutError}
                onSignedOut={() => navigate('/iniciar-sesion', { replace: true })}
              />
            </div>
          </aside>

          <main className="patient-main">
            {dashboardSection}
          </main>
      </div>
    )
  }

  if (isLoading) {
    pageContent = (
        <>
          <h1>Bienvenida</h1>
          <p className="subtitle">Cargando tu cuenta…</p>
        </>
    )
  }

  return (
    <AuthCard wide fullPage>
      {pageContent}
    </AuthCard>
  )
}
