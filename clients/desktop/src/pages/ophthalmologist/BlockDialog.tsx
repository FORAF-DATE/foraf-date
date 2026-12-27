import BlockForm from '../../components/ui/BlockForm'
import Dialog from '../../components/ui/Dialog'
import { useBlockForm } from '../../hooks/useBlockForm'
import { useBlockTimes } from '../../hooks/useBlockTimes'
import type { Specialist } from '../../types/specialist'
import type { ScheduleBlock } from '../../types/schedule'

interface BlockDialogProps {
  specialist: Specialist
  onClose: () => void
  onCreated: (block: ScheduleBlock) => void
}

export default function BlockDialog({ specialist, onClose, onCreated }: BlockDialogProps) {
  const form = useBlockForm(specialist.id, onCreated)
  const times = useBlockTimes(specialist)

  return (
    <Dialog title="Nuevo bloqueo" onClose={onClose} busy={form.saving}>
      <BlockForm values={form.values} times={times} errors={form.errors} formError={form.formError} saving={form.saving}
        onChange={form.change} onSubmit={form.submit} onCancel={onClose} />
    </Dialog>
  )
}
