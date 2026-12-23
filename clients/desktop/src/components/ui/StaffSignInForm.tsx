import type { ChangeEvent, FormEvent } from 'react'
import type { SignInErrors, SignInValues } from '../../utils/staffSignIn'
import Button from './Button'
import TextField from './TextField'

interface StaffSignInFormProps {
  values: SignInValues
  errors: SignInErrors
  isSubmitting: boolean
  onChange: (event: ChangeEvent<HTMLInputElement>) => void
  onSubmit: (event: FormEvent<HTMLFormElement>) => void
}

export default function StaffSignInForm({ values, errors, isSubmitting, onChange, onSubmit }: StaffSignInFormProps) {
  return (
    <form onSubmit={onSubmit} noValidate>
      <TextField id="username" name="username" label="Nombre de usuario" type="text" autoComplete="username"
        placeholder="Ingresa tu usuario" value={values.username} onChange={onChange} error={errors.username} />
      <TextField id="password" name="password" label="Contraseña" type="password" autoComplete="current-password"
        placeholder="Ingresa tu contraseña" value={values.password} onChange={onChange} error={errors.password} />
      <Button type="submit" disabled={isSubmitting}>
        {isSubmitting ? 'Ingresando...' : 'Ingresar'}
      </Button>
    </form>
  )
}
