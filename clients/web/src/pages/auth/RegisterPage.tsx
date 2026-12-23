import type { FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import AuthCard from '../../components/layout/AuthCard'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import TextField from '../../components/ui/TextField'
import { useFormState } from '../../hooks/useFormState'
import { registerPatient } from '../../services/authService'
import type { ApiField } from '../../types/auth'
import {
  USERNAME_LENGTH_MESSAGE,
  describeRegistrationError,
  emptyRegistration,
  validateRegistration,
} from '../../utils/authForms'

export default function RegisterPage() {
  const navigate = useNavigate()
  const form = useFormState<ApiField>(emptyRegistration)
  const { values, fieldErrors, formError, isSubmitting, handleChange } = form

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    return form.submit(event, {
      validate: validateRegistration,
      run: async () => {
        await registerPatient(values)
        form.setValues(emptyRegistration)
        navigate(PATHS.signIn, { state: { accountCreated: true } })
      },
      describeError: describeRegistrationError,
      fallbackMessage: 'No pudimos crear la cuenta. Inténtalo de nuevo.',
    })
  }

  return (
    <AuthCard>
      <h1>Crea tus credenciales</h1>
      <p className="subtitle">Configura el acceso a FORAF-DATE.</p>

      <FormError message={formError} />

      <form onSubmit={handleSubmit} noValidate>
        <TextField
          id="username"
          label="Nombre de usuario"
          type="text"
          autoComplete="username"
          placeholder="Ej. ana.vera"
          value={values.username}
          onChange={handleChange}
          error={fieldErrors.username}
          hint={USERNAME_LENGTH_MESSAGE}
        />
        <TextField
          id="password"
          label="Contraseña"
          type="password"
          autoComplete="new-password"
          placeholder="Ingresa tu contraseña"
          value={values.password}
          onChange={handleChange}
          error={fieldErrors.password}
          hint="15 a 128 caracteres. Se permiten espacios."
        />
        <TextField
          id="passwordConfirmation"
          label="Confirmar contraseña"
          type="password"
          autoComplete="new-password"
          placeholder="Repite tu contraseña"
          value={values.passwordConfirmation}
          onChange={handleChange}
          error={fieldErrors.passwordConfirmation}
        />

        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting ? 'Creando cuenta...' : formError ? 'Reintentar' : 'Crear cuenta'}
        </Button>
      </form>

      <Link to={PATHS.signIn} className="footer-note">
        ¿Ya tienes cuenta? Iniciar sesión
      </Link>
    </AuthCard>
  )
}
