import type { FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import AuthCard from '../../components/AuthCard/AuthCard'
import FormError from '../../components/FormError/FormError'
import TextField from '../../components/TextField/TextField'
import { useFormState, type ServerErrorDescription } from '../../hooks/useFormState'
import { registerPatient } from '../../services/authApi'
import type { ApiField } from '../../types/auth'
import { REQUIRED_MESSAGES, describeRequired } from '../../utils/authMessages'

type RegistrationValues = Record<ApiField, string>

const initialValues: RegistrationValues = {
  username: '',
  password: '',
  passwordConfirmation: '',
}

const USERNAME_LENGTH_MESSAGE = 'Usa entre 4 y 30 caracteres.'
const PASSWORD_LENGTH_MESSAGE = 'Usa entre 15 y 128 caracteres.'
const PASSWORD_MISMATCH_MESSAGE = 'Las contraseñas no coinciden.'

function validate(values: RegistrationValues): Partial<RegistrationValues> {
  const errors: Partial<RegistrationValues> = {}

  if (values.username.trim().length === 0) {
    errors.username = REQUIRED_MESSAGES.username
  } else if (values.username.length < 4 || values.username.length > 30) {
    errors.username = USERNAME_LENGTH_MESSAGE
  }

  if (values.password.trim().length === 0) {
    errors.password = REQUIRED_MESSAGES.password
  } else if (values.password.length < 15 || values.password.length > 128) {
    errors.password = PASSWORD_LENGTH_MESSAGE
  }

  if (values.passwordConfirmation.trim().length === 0) {
    errors.passwordConfirmation = REQUIRED_MESSAGES.passwordConfirmation
  } else if (values.password !== values.passwordConfirmation) {
    errors.passwordConfirmation = PASSWORD_MISMATCH_MESSAGE
  }

  return errors
}

function describeServerError(code: string, field: string | undefined): ServerErrorDescription<ApiField> {
  switch (code) {
    case 'REQUIRED':
      return describeRequired(field, ['username', 'password', 'passwordConfirmation'])
    case 'USERNAME_LENGTH':
      return { field: 'username', message: USERNAME_LENGTH_MESSAGE }
    case 'PASSWORD_LENGTH':
      return { field: 'password', message: PASSWORD_LENGTH_MESSAGE }
    case 'PASSWORD_MISMATCH':
      return { field: 'passwordConfirmation', message: PASSWORD_MISMATCH_MESSAGE }
    case 'USERNAME_TAKEN':
      return { field: 'username', message: 'Ese usuario ya está en uso. Elige otro.' }
    default:
      return { message: 'No pudimos crear la cuenta. Inténtalo de nuevo.' }
  }
}

export default function RegisterPage() {
  const navigate = useNavigate()
  const form = useFormState<ApiField>(initialValues)
  const { values, fieldErrors, formError, isSubmitting, handleChange } = form

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    return form.submit(event, {
      validate,
      run: async () => {
        await registerPatient(values)
        form.setValues(initialValues)
        navigate('/iniciar-sesion', { state: { accountCreated: true } })
      },
      describeError: describeServerError,
      fallbackMessage: 'No pudimos crear la cuenta. Inténtalo de nuevo.',
    })
  }

  return (
    <AuthCard fullPage>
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

        <button type="submit" disabled={isSubmitting}>
          {isSubmitting ? 'Creando cuenta...' : formError ? 'Reintentar' : 'Crear cuenta'}
        </button>
      </form>

      <Link to="/iniciar-sesion" className="footer-note">
        ¿Ya tienes cuenta? Iniciar sesión
      </Link>
    </AuthCard>
  )
}
