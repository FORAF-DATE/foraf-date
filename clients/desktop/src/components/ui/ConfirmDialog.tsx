import Button from './Button'
import Dialog from './Dialog'
import { FormError } from './Feedback'

interface ConfirmDialogProps {
  title: string
  message: string
  confirmLabel: string
  busy: boolean
  error: string | null
  onConfirm: () => void
  onCancel: () => void
}

export default function ConfirmDialog({ title, message, confirmLabel, busy, error, onConfirm, onCancel }: ConfirmDialogProps) {
  return (
    <Dialog title={title} onClose={onCancel} busy={busy}>
      <p className="dialog-message">{message}</p>
      <FormError message={error} />
      <div className="dialog-actions">
        <Button className="btn btn-secondary" onClick={onCancel} disabled={busy}>Cancelar</Button>
        <Button className="btn btn-primary" onClick={onConfirm} disabled={busy}>
          {busy ? 'Guardando...' : confirmLabel}
        </Button>
      </div>
    </Dialog>
  )
}
