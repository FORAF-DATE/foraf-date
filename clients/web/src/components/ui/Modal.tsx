import type { ReactNode } from 'react'
import { useDialogFocus } from '../../hooks/useDialogFocus'
import Button from './Button'

interface ModalProps {
  id: string
  eyebrow: string
  title: string
  busy: boolean
  onClose: () => void
  children: ReactNode
}

/** A dialog that closes with the backdrop, Escape or its button, unless it is busy; it restores the focus on close. */
export default function Modal({ id, eyebrow, title, busy, onClose, children }: ModalProps) {
  const dialogRef = useDialogFocus()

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
        onKeyDown={(event) => {
          if (event.key === 'Escape' && !busy) onClose()
        }}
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
