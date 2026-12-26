import { useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import Dialog from '../../components/ui/Dialog'
import { FormError } from '../../components/ui/Feedback'
import TextField from '../../components/ui/TextField'
import { useReceptionAction } from '../../hooks/useReceptionAction'

interface ReasonDialogProps {
  title: string
  save: (reason: string) => Promise<unknown>
  onSaved: () => void
  onClose: () => void
}

/** A correction that has to say why. */
export default function ReasonDialog({ title, save, onSaved, onClose }: ReasonDialogProps) {
  const [reason, setReason] = useState('')
  const action = useReceptionAction()

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (!reason.trim()) {
      action.setError('Indica el motivo.')
      return
    }
    if (await action.run('correct', () => save(reason.trim()), '')) onSaved()
  }

  return (
    <Dialog title={title} busy={action.busy} onClose={onClose}>
      <form onSubmit={(event) => void submit(event)}>
        <TextField id="reason" label="Motivo" maxLength={500} value={reason}
          onChange={(event) => setReason(event.target.value)} />
        <FormError message={action.error} />
        <div className="dialog-actions">
          <Button className="btn btn-secondary" disabled={action.busy} onClick={onClose}>Cancelar</Button>
          <Button type="submit" className="btn btn-primary" disabled={action.busy}>Guardar</Button>
        </div>
      </form>
    </Dialog>
  )
}
