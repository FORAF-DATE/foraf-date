import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AuthCard from '../../components/AuthCard'
import SignOutButton from '../../components/SignOutButton'
import {
  ApiConnectionError,
  ApiRequestError,
  getCurrentPatient,
} from '../../services/authApi'
import { clearToken, getToken } from '../../services/session'

const SESSION_ERROR_CODES = ['SESSION_EXPIRED', 'SESSION_INVALID', 'SESSION_REQUIRED']

export default function WelcomePage() {
  const navigate = useNavigate()
  const [username, setUsername] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [isLoading, setIsLoading] = useState(true)
  const [signOutError, setSignOutError] = useState<string | null>(null)
  const [attempt, setAttempt] = useState(0)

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

  return (
    <AuthCard>
      {isLoading ? (
        <>
          <h1>Bienvenida</h1>
          <p className="subtitle">Cargando tu cuenta…</p>
        </>
      ) : username ? (
        <>
          <h1>Bienvenida, {username}</h1>
          <p className="subtitle">Tu sesión está activa.</p>

          <div className="user-panel">
            <div className="meta-group">
              <div className="meta-label">USUARIO</div>
              <div className="meta-value-username">{username}</div>
            </div>
          </div>

          {signOutError && (
            <div className="form-error" role="alert">
              {signOutError}
            </div>
          )}

          <SignOutButton
            onError={setSignOutError}
            onSignedOut={() => navigate('/iniciar-sesion', { replace: true })}
          />
        </>
      ) : (
        <>
          <h1>Bienvenida</h1>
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
      )}
    </AuthCard>
  )
}
