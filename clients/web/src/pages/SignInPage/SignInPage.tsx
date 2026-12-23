import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import AuthCard from '../../components/AuthCard/AuthCard'
import FormError from '../../components/FormError/FormError'
import Notice from '../../components/Notice/Notice'
import TextField from '../../components/TextField/TextField'
import { useFormState, type ServerErrorDescription } from '../../hooks/useFormState'
import { CONNECTION_ERROR_MESSAGE } from '../../services/apiClient'
import { signInPatient } from '../../services/authApi'
import { REQUIRED_MESSAGES, describeRequired } from '../../utils/authMessages'

type SignInField = 'username' | 'password'
type SignInValues = Record<SignInField, string>

const initialValues: SignInValues = {
  username: '',
  password: '',
}

function validate(values: SignInValues): Partial<SignInValues> {
  const errors: Partial<SignInValues> = {}
  if (values.username.trim().length === 0) errors.username = REQUIRED_MESSAGES.username
  if (values.password.trim().length === 0) errors.password = REQUIRED_MESSAGES.password
  return errors
}

function describeServerError(code: string, field: string | undefined): ServerErrorDescription<SignInField> {
  switch (code) {
    case 'REQUIRED':
      return describeRequired(field, ['username', 'password'])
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
  const state = location.state as { message?: unknown; accountCreated?: unknown } | null
  const [showAccountCreated, setShowAccountCreated] = useState(state?.accountCreated === true)
  const form = useFormState<SignInField>(
    initialValues,
    typeof state?.message === 'string' ? state.message : null,
  )
  const { values, fieldErrors, formError, isSubmitting, handleChange } = form

  useEffect(() => {
    if (!showAccountCreated) return
    // Drop the navigation state so a page reload does not show the notice again.
    navigate(location.pathname, { replace: true, state: null })
    const timer = window.setTimeout(() => setShowAccountCreated(false), 4000)
    return () => window.clearTimeout(timer)
  }, [showAccountCreated, navigate, location.pathname])

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    return form.submit(event, {
      validate,
      run: async () => {
        await signInPatient(values)
        navigate('/bienvenida', { replace: true })
      },
      describeError: describeServerError,
      fallbackMessage: 'No pudimos iniciar sesión. Inténtalo de nuevo.',
    })
  }

  const buttonLabel = isSubmitting
    ? 'Ingresando...'
    : formError === CONNECTION_ERROR_MESSAGE
      ? 'Reintentar'
      : 'Ingresar'

  return (
    <AuthCard fullPage>
      {showAccountCreated && <Notice>Cuenta creada</Notice>}
      <h1>Iniciar sesión</h1>
      <p className="subtitle">Entra con tu usuario y contraseña.</p>

      <FormError message={formError} />

      <form onSubmit={handleSubmit} noValidate>
        <TextField
          id="username"
          label="Nombre de usuario"
          type="text"
          autoComplete="username"
          placeholder="Ingresa tu usuario"
          value={values.username}
          onChange={handleChange}
          error={fieldErrors.username}
        />
        <TextField
          id="password"
          label="Contraseña"
          type="password"
          autoComplete="current-password"
          placeholder="Ingresa tu contraseña"
          value={values.password}
          onChange={handleChange}
          error={fieldErrors.password}
        />

        <button type="submit" disabled={isSubmitting}>
          {buttonLabel}
        </button>
      </form>

      <Link to="/registro" className="footer-note">
        ¿Primera vez? Crear cuenta
      </Link>
    </AuthCard>
  )
}
