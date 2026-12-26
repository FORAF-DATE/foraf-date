import Button from '../../components/ui/Button'
import Dialog from '../../components/ui/Dialog'
import { FormError } from '../../components/ui/Feedback'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { useTimeChoice } from '../../hooks/useTimeChoice'
import { rescheduleAppointment } from '../../services/appointmentService'
import type { BoardAppointment } from '../../types/appointment'
import { dayInClinic } from '../../utils/clinicTime'
import TimeFields from './TimeFields'

interface RescheduleDialogProps {
  appointment: BoardAppointment
  liveVersion: number
  onMoved: () => void
  onClose: () => void
}

export default function RescheduleDialog({ appointment, liveVersion, onMoved, onClose }: RescheduleDialogProps) {
  const action = useReceptionAction()
  const choice = useTimeChoice(appointment.serviceId, appointment.specialistId, liveVersion,
    dayInClinic(appointment.startAt))

  async function move() {
    if (!choice.specialistId || !choice.startAt) {
      action.setError('Completa los campos obligatorios.')
      return
    }
    const moved = await action.run('reschedule',
      () => rescheduleAppointment(appointment.id, choice.specialistId, choice.startAt), '')
    if (moved) onMoved()
  }

  return (
    <Dialog title={`Reprogramar: ${appointment.patientName ?? 'cita'}`} busy={action.busy} onClose={onClose}>
      <TimeFields choice={choice} />
      <FormError message={action.error} />
      <div className="dialog-actions">
        <Button className="btn btn-secondary" disabled={action.busy} onClick={onClose}>Cancelar</Button>
        <Button className="btn btn-primary" disabled={action.busy} onClick={() => void move()}>
          {action.busy ? 'Guardando...' : 'Reprogramar'}
        </Button>
      </div>
    </Dialog>
  )
}
