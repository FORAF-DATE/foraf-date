import type { FormEvent } from 'react'
import Button from './Button'
import TextField from './TextField'

interface PriceFormProps {
  value: string
  error: string | null
  saving: boolean
  onChange: (value: string) => void
  onSubmit: (event: FormEvent<HTMLFormElement>) => void
}

export default function PriceForm({ value, error, saving, onChange, onSubmit }: PriceFormProps) {
  return (
    <form onSubmit={onSubmit} noValidate className="price-form">
      <TextField id="standard-price" label="Nuevo precio (USD)" type="text" inputMode="decimal" placeholder="Ej. 25.00"
        value={value} error={error} onChange={(event) => onChange(event.target.value)} />
      <Button type="submit" className="btn btn-primary" disabled={saving}>
        {saving ? 'Guardando...' : 'Guardar precio'}
      </Button>
    </form>
  )
}
