import type { ReactNode } from 'react'
import { useDialog } from '../../hooks/useDialog'
import Button from './Button'

interface ModalProps {
  id: string
  eyebrow: string
  title: string
  busy: boolean
  onClose: () => void
  children: ReactNode
}

/** A dialog that closes with the backdrop, Escape or its button, unless it is busy. */
export default function Modal({ id, eyebrow, title, busy, onClose, children }: ModalProps) {
  const dialogRef = useDialog<HTMLElement>(onClose, busy)

  return (
    <div
      className="profile-modal-backdrop"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget && !busy) onClose()
      }}
    >
      <section
        ref={dialogRef}
        className="profile-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby={id}
        tabIndex={-1}
      >
        <header className="profile-modal-header">
          <div>
            <p className="eyebrow">{eyebrow}</p>
            <h2 id={id}>{title}</h2>
          </div>
          <Button className="profile-modal-close" aria-label="Cerrar formulario" disabled={busy} onClick={onClose}>
            ×
          </Button>
        </header>
        {children}
      </section>
    </div>
  )
}
