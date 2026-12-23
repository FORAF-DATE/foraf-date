import ConfirmDialog from '../../components/ui/ConfirmDialog'
import { useReleaseBlock } from '../../hooks/useReleaseBlock'
import type { ScheduleBlock } from '../../types/schedule'
import { blockTypeLabel } from '../../utils/blockForm'
import { formatDateTime } from '../../utils/formatters'

interface ReleaseDialogProps {
  specialistId: string
  block: ScheduleBlock
  onClose: () => void
  onReleased: (block: ScheduleBlock) => void
}

export default function ReleaseDialog({ specialistId, block, onClose, onReleased }: ReleaseDialogProps) {
  const { busy, error, release } = useReleaseBlock(specialistId, block, onReleased)

  return (
    <ConfirmDialog
      title="Confirmar liberación"
      message={`${blockTypeLabel(block.blockType)} del ${formatDateTime(block.startAt)} al ${formatDateTime(block.endAt)}: esas horas volverán a estar disponibles.`}
      confirmLabel="Liberar"
      busy={busy}
      error={error}
      onConfirm={() => void release()}
      onCancel={onClose}
    />
  )
}
