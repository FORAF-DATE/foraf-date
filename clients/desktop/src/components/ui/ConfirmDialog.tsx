import Dialog from './Dialog'

interface ConfirmDialogProps {
  title: string
  message: string
  confirmLabel: string
  busyLabel: string
  busy: boolean
  error: string | null
  onConfirm: () => void
  onCancel: () => void
}

export default function ConfirmDialog({
  title, message, confirmLabel, busyLabel, busy, error, onConfirm, onCancel,
}: ConfirmDialogProps) {
  return (
    <Dialog title={title} onClose={onCancel} busy={busy}>
      <p className="dialog-message">{message}</p>
      {error && <p className="form-error" role="alert">{error}</p>}
      <div className="dialog-actions">
        <button type="button" className="btn btn-secondary" onClick={onCancel} disabled={busy}>Cancelar</button>
        <button type="button" className="btn btn-primary" onClick={onConfirm} disabled={busy}>
          {busy ? busyLabel : confirmLabel}
        </button>
      </div>
    </Dialog>
  )
}
