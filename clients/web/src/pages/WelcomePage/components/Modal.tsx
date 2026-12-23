import { useEffect, useRef, type ReactNode } from 'react'

interface ModalProps {
  id: string
  eyebrow: string
  title: string
  busy?: boolean
  onClose: () => void
  children: ReactNode
}

/** A dialog that closes with the backdrop, Escape or its button, unless it is busy; it restores the focus on close. */
export default function Modal({ id, eyebrow, title, busy = false, onClose, children }: ModalProps) {
  const dialogRef = useRef<HTMLElement>(null)

  useEffect(() => {
    const previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null
    dialogRef.current?.querySelector<HTMLElement>('input')?.focus()
    return () => {
      if (previousFocus?.isConnected) previousFocus.focus()
    }
  }, [])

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
          <button type="button" className="profile-modal-close" aria-label="Cerrar formulario" disabled={busy} onClick={onClose}>
            ×
          </button>
        </header>
        {children}
      </section>
    </div>
  )
}
