import BlockForm from '../../components/ui/BlockForm'
import Dialog from '../../components/ui/Dialog'
import { useBlockForm } from '../../hooks/useBlockForm'
import type { ScheduleBlock } from '../../types/schedule'

interface BlockDialogProps {
  specialistId: string
  onClose: () => void
  onCreated: (block: ScheduleBlock) => void
}

export default function BlockDialog({ specialistId, onClose, onCreated }: BlockDialogProps) {
  const form = useBlockForm(specialistId, onCreated)

  return (
    <Dialog title="Nuevo bloqueo" onClose={onClose} busy={form.saving}>
      <BlockForm values={form.values} errors={form.errors} formError={form.formError} saving={form.saving}
        onChange={form.change} onSubmit={form.submit} onCancel={onClose} />
    </Dialog>
  )
}
