import type { FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import AuthCard from '../../components/layout/AuthCard'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import TextField from '../../components/ui/TextField'
import { useAccountCreatedNotice } from '../../hooks/useAccountCreatedNotice'
import { useFormState } from '../../hooks/useFormState'
import { signInPatient } from '../../services/authService'
import { describeSignInError, emptySignIn, validateSignIn, type SignInField } from '../../utils/authForms'

export default function SignInPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const state = location.state as { message?: unknown; accountCreated?: unknown } | null
  const showAccountCreated = useAccountCreatedNotice(state?.accountCreated === true)
  const form = useFormState<SignInField>(
    emptySignIn,
    typeof state?.message === 'string' ? state.message : null,
  )
  const { values, fieldErrors, formError, connectionFailed, isSubmitting, handleChange } = form

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    return form.submit(event, {
      validate: validateSignIn,
      run: async () => {
        await signInPatient(values)
        navigate(PATHS.home, { replace: true })
      },
      describeError: describeSignInError,
      fallbackMessage: 'No pudimos iniciar sesión. Inténtalo de nuevo.',
    })
  }

  const buttonLabel = isSubmitting
    ? 'Ingresando...'
    : connectionFailed
      ? 'Reintentar'
      : 'Ingresar'

  return (
    <AuthCard>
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

        <Button type="submit" disabled={isSubmitting}>
          {buttonLabel}
        </Button>
      </form>

      <Link to={PATHS.register} className="footer-note">
        ¿Primera vez? Crear cuenta
      </Link>
    </AuthCard>
  )
}
