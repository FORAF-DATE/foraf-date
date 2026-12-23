import type { ReactNode } from 'react'
import Button from './Button'

export function Loading({ message = 'Cargando…' }: { message?: string }) {
  return <p role="status" className="field-hint">{message}</p>
}

export function SuccessNotice({ message }: { message: string | null }) {
  return message ? <p className="notice-success" role="status">{message}</p> : null
}

export function FormError({ message }: { message: string | null }) {
  return message ? <p className="form-error" role="alert">{message}</p> : null
}

function EmptyState({ children }: { children: ReactNode }) {
  return <div className="empty-state">{children}</div>
}

export const NoData = () => (
  <EmptyState>
    <p>No hay información para mostrar.</p>
  </EmptyState>
)

export const NoMatches = ({ onClear }: { onClear: (() => void) | null }) => (
  <EmptyState>
    <p>Ningún resultado coincide con los filtros.</p>
    {onClear && <Button className="btn btn-secondary" onClick={onClear}>Limpiar filtros</Button>}
  </EmptyState>
)
