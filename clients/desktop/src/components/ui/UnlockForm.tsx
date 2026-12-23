import type { FormEvent } from 'react'
import Button from './Button'
import { FormError } from './Feedback'
import TextField from './TextField'

interface UnlockFormProps {
  password: string
  error: string | null
  unlocking: boolean
  onChange: (password: string) => void
  onSubmit: (event: FormEvent) => void
}

export default function UnlockForm({ password, error, unlocking, onChange, onSubmit }: UnlockFormProps) {
  return (
    <form className="form-stack" onSubmit={onSubmit} noValidate>
      <p className="field-hint">Escribe tu contraseña para ver y cambiar el estado de las cuentas. No se guarda.</p>
      <TextField id="admin-password" label="Tu contraseña" type="password" autoComplete="current-password"
        value={password} onChange={(event) => onChange(event.target.value)} disabled={unlocking} />
      <FormError message={error} />
      <div>
        <Button type="submit" className="btn btn-primary" disabled={unlocking}>
          {unlocking ? 'Verificando...' : 'Ver personal'}
        </Button>
      </div>
    </form>
  )
}
