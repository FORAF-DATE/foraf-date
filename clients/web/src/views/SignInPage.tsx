import { useState, type ChangeEvent, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import {
  ApiConnectionError,
  ApiRequestError,
  CONNECTION_ERROR_MESSAGE,
  signInPatient,
} from '../api'
import { setToken } from '../session'

type SignInField = 'username' | 'password'
type SignInValues = Record<SignInField, string>
type FieldErrors = Partial<Record<SignInField, string>>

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
): { field?: SignInField; message: string } {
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
      return { message: 'Tu cuenta no está disponible. Contacta al soporte.' }
    case 'ACCOUNT_TYPE_FORBIDDEN':
      return { message: 'Esta cuenta no tiene acceso al portal de pacientes.' }
    case 'MALFORMED_REQUEST':
      return { message: 'Revisa los datos e inténtalo de nuevo.' }
    default:
      return { message: 'No pudimos iniciar sesión. Inténtalo de nuevo.' }
  }
}

export default function SignInPage() {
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
    const field = event.target.name as SignInField
    const value = event.target.value
    setValues((current) => ({ ...current, [field]: value }))
    setFieldErrors((current) => {
      const next = { ...current }
      delete next[field]
      return next
    })
    setFormError(null)
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()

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
      const { token } = await signInPatient(values)
      setToken(token)
      navigate('/bienvenida', { replace: true })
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

  const buttonLabel = isSubmitting
    ? 'Ingresando...'
    : formError === CONNECTION_ERROR_MESSAGE
      ? 'Reintentar'
      : 'Ingresar'

  return (
    <section className="card">
      <header className="topbar">
        <span className="brand-badge" aria-hidden="true">
          F
        </span>
        <span className="brand">FORAF-DATE</span>
      </header>

      <div className="card-body">
        <div className="form-container">
          <h1>Iniciar sesión</h1>
          <p className="subtitle">Entra con tu usuario y contraseña.</p>

          {formError && (
            <p className="form-error" role="alert">
              {formError}
            </p>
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
              {buttonLabel}
            </button>
          </form>

          <Link to="/registro" className="footer-note">
            ¿Primera vez? Crear cuenta
          </Link>
        </div>
      </div>
    </section>
  )
}
