import { useState } from 'react'
import Button from '../../components/ui/Button'
import Dialog from '../../components/ui/Dialog'
import { FormError } from '../../components/ui/Feedback'
import TextField from '../../components/ui/TextField'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { useTimeChoice } from '../../hooks/useTimeChoice'
import { rescheduleAppointment } from '../../services/appointmentService'
import type { BoardAppointment } from '../../types/appointment'
import { dayInClinic, todayInClinic } from '../../utils/clinicTime'
import TimeFields from './TimeFields'

interface RescheduleDialogProps {
  appointment: Pick<BoardAppointment, 'id' | 'patientName' | 'serviceId' | 'specialistId' | 'startAt'>
  /** An exception authorized by administration has to say why. */
  requireReason?: boolean
  liveVersion: number
  onMoved: () => void
  onClose: () => void
}

export default function RescheduleDialog({ appointment, requireReason = false, liveVersion, onMoved, onClose }: RescheduleDialogProps) {
  const action = useReceptionAction()
  const [reason, setReason] = useState('')
  // A not attended appointment is from a day already over: start looking from today.
  const day = dayInClinic(appointment.startAt)
  const choice = useTimeChoice(appointment.serviceId, appointment.specialistId, liveVersion,
    day < todayInClinic() ? todayInClinic() : day, { appointmentId: appointment.id })

  async function move() {
    if (!choice.specialistId || !choice.startAt) {
      action.setError('Completa los campos obligatorios.')
      return
    }
    if (requireReason && !reason.trim()) {
      action.setError('Indica el motivo.')
      return
    }
    const moved = await action.run('reschedule',
      () => rescheduleAppointment(appointment.id, choice.specialistId, choice.startAt,
        requireReason ? reason.trim() : undefined), '')
    if (moved) onMoved()
  }

  return (
    <Dialog title={`Reprogramar: ${appointment.patientName ?? 'cita'}`} busy={action.busy} onClose={onClose}>
      <TimeFields choice={choice} />
      {requireReason && (
        <TextField id="reschedule-reason" label="Motivo" maxLength={500} value={reason}
          onChange={(event) => setReason(event.target.value)} />
      )}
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
