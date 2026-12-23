import { useId, type ReactNode } from 'react'
import { useDialog } from '../../hooks/useDialog'

interface DialogProps {
  title: string
  onClose: () => void
  children: ReactNode
  /** A dialog that is busy cannot be dismissed with Escape or by clicking outside. */
  busy: boolean
}

/** Modal dialog labelled by its title. */
export default function Dialog({ title, onClose, children, busy }: DialogProps) {
  const titleId = useId()
  const panelRef = useDialog<HTMLDivElement>(onClose, busy)

  return (
    <div className="dialog-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget && !busy) onClose() }}>
      <div className="dialog" role="dialog" aria-modal="true" aria-labelledby={titleId} ref={panelRef} tabIndex={-1}>
        <h2 id={titleId} className="dialog-title">{title}</h2>
        {children}
      </div>
    </div>
  )
}
