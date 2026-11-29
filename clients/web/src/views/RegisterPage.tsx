import { useState, type ChangeEvent, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { ApiConnectionError, ApiRequestError, registerPatient, type ApiField } from '../api'

type RegistrationValues = Record<ApiField, string>
type FieldErrors = Partial<Record<ApiField, string>>

interface RegisterPageProps {
  onRegistered: () => void
}

const initialValues: RegistrationValues = {
  username: '',
  password: '',
  passwordConfirmation: '',
}

function validate(values: RegistrationValues): FieldErrors {
  const errors: FieldErrors = {}

  if (values.username.trim().length === 0) {
    errors.username = 'Ingresa tu usuario.'
  } else if (values.username.length < 4 || values.username.length > 30) {
    errors.username = 'Usa entre 4 y 30 caracteres.'
  }

  if (values.password.trim().length === 0) {
    errors.password = 'Ingresa tu contraseña.'
  } else if (values.password.length < 15 || values.password.length > 128) {
    errors.password = 'Usa entre 15 y 128 caracteres.'
  }

  if (values.passwordConfirmation.trim().length === 0) {
    errors.passwordConfirmation = 'Repite tu contraseña.'
  } else if (values.password !== values.passwordConfirmation) {
    errors.passwordConfirmation = 'Las contraseñas no coinciden.'
  }

  return errors
}

function describeServerError(
  code: string,
  field: string | undefined,
): { field?: ApiField; message: string } {
  switch (code) {
    case 'REQUIRED':
      if (field === 'username') return { field, message: 'Ingresa tu usuario.' }
      if (field === 'password') return { field, message: 'Ingresa tu contraseña.' }
      if (field === 'passwordConfirmation') {
        return { field, message: 'Repite tu contraseña.' }
      }
      return { message: 'Revisa los datos e inténtalo de nuevo.' }
    case 'USERNAME_LENGTH':
      return { field: 'username', message: 'Usa entre 4 y 30 caracteres.' }
    case 'PASSWORD_LENGTH':
      return { field: 'password', message: 'Usa entre 15 y 128 caracteres.' }
    case 'PASSWORD_MISMATCH':
      return { field: 'passwordConfirmation', message: 'Las contraseñas no coinciden.' }
    case 'USERNAME_TAKEN':
      return { field: 'username', message: 'Ese usuario ya está en uso. Elige otro.' }
    default:
      return { message: 'No pudimos crear la cuenta. Inténtalo de nuevo.' }
  }
}

export default function RegisterPage({ onRegistered }: RegisterPageProps) {
  const [values, setValues] = useState<RegistrationValues>(initialValues)
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [isSubmitting, setIsSubmitting] = useState(false)

  function handleChange(event: ChangeEvent<HTMLInputElement>) {
    const field = event.target.name as ApiField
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
      await registerPatient(values)
      setValues(initialValues)
      onRegistered()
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
        setFormError('No pudimos crear la cuenta. Inténtalo de nuevo.')
      }
    } finally {
      setIsSubmitting(false)
    }
  }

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
          <h1>Crea tus credenciales</h1>
          <p className="subtitle">Configura el acceso a FORAF-DATE.</p>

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
                placeholder="Ej. ana.vera"
                value={values.username}
                onChange={handleChange}
                aria-invalid={Boolean(fieldErrors.username)}
                aria-describedby={fieldErrors.username ? 'username-error' : 'username-hint'}
              />
              {fieldErrors.username ? (
                <p className="field-error" id="username-error" role="alert">
                  {fieldErrors.username}
                </p>
              ) : (
                <p className="field-hint" id="username-hint">
                  Usa entre 4 y 30 caracteres.
                </p>
              )}
            </div>

            <div className="field">
              <label htmlFor="password">Contraseña</label>
              <input
                id="password"
                name="password"
                type="password"
                autoComplete="new-password"
                placeholder="Ingresa tu contraseña"
                value={values.password}
                onChange={handleChange}
                aria-invalid={Boolean(fieldErrors.password)}
                aria-describedby={fieldErrors.password ? 'password-error' : 'password-hint'}
              />
              {fieldErrors.password ? (
                <p className="field-error" id="password-error" role="alert">
                  {fieldErrors.password}
                </p>
              ) : (
                <p className="field-hint" id="password-hint">
                  15 a 128 caracteres. Se permiten espacios.
                </p>
              )}
            </div>

            <div className="field">
              <label htmlFor="passwordConfirmation">Confirmar contraseña</label>
              <input
                id="passwordConfirmation"
                name="passwordConfirmation"
                type="password"
                autoComplete="new-password"
                placeholder="Repite tu contraseña"
                value={values.passwordConfirmation}
                onChange={handleChange}
                aria-invalid={Boolean(fieldErrors.passwordConfirmation)}
                aria-describedby={
                  fieldErrors.passwordConfirmation ? 'passwordConfirmation-error' : undefined
                }
              />
              {fieldErrors.passwordConfirmation && (
                <p className="field-error" id="passwordConfirmation-error" role="alert">
                  {fieldErrors.passwordConfirmation}
                </p>
              )}
            </div>

            <button type="submit" disabled={isSubmitting}>
              {isSubmitting ? 'Creando cuenta...' : formError ? 'Reintentar' : 'Crear cuenta'}
            </button>
          </form>

          <Link to="/iniciar-sesion" className="footer-note">
            ¿Ya tienes cuenta? Iniciar sesión
          </Link>
        </div>
      </div>
    </section>
  )
}
