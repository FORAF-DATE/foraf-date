import { useState, type ChangeEvent, type FormEvent } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import {
  ApiConnectionError,
  ApiRequestError,
  CONNECTION_ERROR_MESSAGE,
  signInStaff,
  type StaffSignInField,
} from '../api'
import { setStaffSession } from '../session'

type SignInValues = Record<StaffSignInField, string>
type FieldErrors = Partial<Record<StaffSignInField, string>>

const initialValues: SignInValues = {
  username: '',
  password: '',
}

function validate(values: SignInValues): FieldErrors {
  const errors: FieldErrors = {}

  if (values.username.trim().length === 0) {
    errors.username = 'Ingresa tu usuario.'
  }

  if (values.password.trim().length === 0) {
    errors.password = 'Ingresa tu contraseña.'
  }

  return errors
}

function describeServerError(
  code: string,
  field: string | undefined,
): { field?: StaffSignInField; message: string } {
  switch (code) {
    case 'REQUIRED':
      if (field === 'username') return { field, message: 'Ingresa tu usuario.' }
      if (field === 'password') return { field, message: 'Ingresa tu contraseña.' }
      return { message: 'Revisa los datos e inténtalo de nuevo.' }
    case 'INVALID_CREDENTIALS':
      return { message: 'El usuario o la contraseña no son correctos.' }
    case 'ACCOUNT_INACTIVE':
      return { message: 'Activa tu cuenta para continuar.' }
    case 'ACCOUNT_DISABLED':
    case 'ACCOUNT_TYPE_FORBIDDEN':
      return { message: 'Esta cuenta no está habilitada para acceder al escritorio.' }
    case 'MALFORMED_REQUEST':
      return { message: 'Revisa los datos e inténtalo de nuevo.' }
    default:
      return { message: 'No pudimos iniciar sesión. Inténtalo de nuevo.' }
  }
}

export default function StaffSignInPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const [values, setValues] = useState<SignInValues>(initialValues)
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [formError, setFormError] = useState<string | null>(() => {
    const state = location.state as { message?: unknown } | null
    return typeof state?.message === 'string' ? state.message : null
  })
  const [isSubmitting, setIsSubmitting] = useState(false)

  function handleChange(event: ChangeEvent<HTMLInputElement>) {
    const field = event.target.name as StaffSignInField
    const value = event.target.value
    setValues((current) => ({ ...current, [field]: value }))
    setFieldErrors((current) => {
      const next = { ...current }
      delete next[field]
      return next
    })
    setFormError(null)
  }

  async function performLogin() {
    const validationErrors = validate(values)
    if (Object.keys(validationErrors).length > 0) {
      setFieldErrors(validationErrors)
      setFormError(null)
      return
    }

    setIsSubmitting(true)
    setFieldErrors({})
    setFormError(null)

    try {
      const response = await signInStaff(values)
      setStaffSession({
        token: response.token,
        name: response.name,
        username: response.username,
        role: response.role,
      })
      navigate('/panel', { replace: true })
    } catch (error) {
      if (error instanceof ApiRequestError) {
        const description = describeServerError(error.code, error.field)
        if (description.field) {
          setFieldErrors({ [description.field]: description.message })
        } else {
          setFormError(description.message)
        }
      } else if (error instanceof ApiConnectionError) {
        setFormError(error.message)
      } else {
        setFormError('No pudimos iniciar sesión. Inténtalo de nuevo.')
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    await performLogin()
  }

  return (
    <div className="desktop-auth-container">
      {/* Main Login Card */}
      <section className="card card-login">
        <header className="topbar">
          <span className="brand-badge" aria-hidden="true">
            F
          </span>
          <span className="brand">FORAF-DATE</span>
        </header>

        <div className="card-body">
          <div className="form-container">
            <h1>Acceso del personal</h1>
            <p className="subtitle">Usa tu cuenta institucional.</p>

            {formError && (
              <div className="form-error" role="alert">
                <div>{formError}</div>
                {formError === CONNECTION_ERROR_MESSAGE && (
                  <div className="error-retry-action">
                    <button
                      type="button"
                      className="btn-retry-inline"
                      onClick={() => void performLogin()}
                    >
                      Reintentar
                    </button>
                  </div>
                )}
              </div>
            )}

            <form onSubmit={handleSubmit} noValidate>
              <div className="field">
                <label htmlFor="username">Nombre de usuario</label>
                <input
                  id="username"
                  name="username"
                  type="text"
                  autoComplete="username"
                  placeholder="Ingresa tu usuario"
                  value={values.username}
                  onChange={handleChange}
                  aria-invalid={Boolean(fieldErrors.username)}
                  aria-describedby={fieldErrors.username ? 'username-error' : undefined}
                />
                {fieldErrors.username && (
                  <p className="field-error" id="username-error" role="alert">
                    {fieldErrors.username}
                  </p>
                )}
              </div>

              <div className="field">
                <label htmlFor="password">Contraseña</label>
                <input
                  id="password"
                  name="password"
                  type="password"
                  autoComplete="current-password"
                  placeholder="Ingresa tu contraseña"
                  value={values.password}
                  onChange={handleChange}
                  aria-invalid={Boolean(fieldErrors.password)}
                  aria-describedby={fieldErrors.password ? 'password-error' : undefined}
                />
                {fieldErrors.password && (
                  <p className="field-error" id="password-error" role="alert">
                    {fieldErrors.password}
                  </p>
                )}
              </div>

              <button type="submit" disabled={isSubmitting}>
                {isSubmitting ? 'Ingresando...' : 'Ingresar'}
              </button>
            </form>
          </div>
        </div>
      </section>

      {/* Acceso por rol Aside Card */}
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
    </div>
  )
}
