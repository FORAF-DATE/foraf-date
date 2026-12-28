import { useState } from 'react'
import { QRCodeSVG } from 'qrcode.react'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Modal from '../../components/ui/Modal'
import Notice from '../../components/ui/Notice'
import { useAppointmentChange } from '../../hooks/useAppointmentChange'
import { deadlineMessage, MAX_RESCHEDULES_MESSAGE } from '../../utils/bookingError'
import { isNotAttended, isUpcoming, NOT_ATTENDED_NOTICE, statusLabel } from '../../utils/appointmentStatus'
import { formatDay, formatTime } from '../../utils/clinicTime'
import type { Appointment } from '../../types/booking'
import RescheduleSection from './RescheduleSection'

interface AppointmentDetailProps {
  appointment: Appointment
  rescheduling: boolean
  onBack: () => void
  onChanged: (message: string) => void
  onSessionLost: () => void
}

/** One appointment with its check-in code and what can still be done with it. */
export default function AppointmentDetail({ appointment, rescheduling, onBack, onChanged, onSessionLost }: AppointmentDetailProps) {
  const [mode, setMode] = useState<'view' | 'cancel' | 'reschedule'>(
    rescheduling && !appointment.deadlinePassed && !appointment.reschedulesExhausted ? 'reschedule' : 'view')
  const [payNotice, setPayNotice] = useState(false)
  // Pressing a change the clinic rules no longer allow explains why instead of opening it.
  const blocked = {
    cancel: appointment.deadlinePassed ? deadlineMessage(appointment.changeDeadlineHours) : '',
    reschedule: appointment.deadlinePassed ? deadlineMessage(appointment.changeDeadlineHours)
      : appointment.reschedulesExhausted ? MAX_RESCHEDULES_MESSAGE : '',
  }
  const [refusal, setRefusal] = useState(rescheduling ? blocked.reschedule : '')
  const change = useAppointmentChange((message) => { setMode('view'); onChanged(message) }, onSessionLost,
    appointment.changeDeadlineHours)
  const open = (next: typeof mode) => {
    change.setError('')
    const reason = next === 'view' ? '' : blocked[next]
    setRefusal(reason)
    if (!reason) setMode(next)
  }
  const confirmed = appointment.status === 'CONFIRMED' && isUpcoming(appointment)
  // The clinic did not attend it, so it can be given a new time.
  const movable = confirmed || isNotAttended(appointment)

  if (mode === 'reschedule' && movable) {
    return (
      <RescheduleSection appointment={appointment} busy={change.busy} error={change.error}
        onError={change.setError} onClose={() => open('view')} onSessionLost={onSessionLost}
        onConfirm={(specialistId, startAt) => change.reschedule(appointment.id, specialistId, startAt)} />
    )
  }

  return (
    <section className="profile-overview">
      <h2>{appointment.serviceName}</h2>
      <p>{appointment.specialistName}</p>
      <p>{formatDay(appointment.startAt)}, {formatTime(appointment.startAt)}</p>
      <p>Estado: {statusLabel(appointment.status)}</p>
      {appointment.needsReschedule && confirmed && (
        <p className="reschedule-warning">Tu cita necesita reprogramarse por un cambio en la agenda.</p>
      )}
      {isNotAttended(appointment) && <p className="reschedule-warning">{NOT_ATTENDED_NOTICE}</p>}
      {confirmed && !appointment.needsReschedule && appointment.checkInToken && (
        <div className="appointment-qr">
          <QRCodeSVG value={appointment.checkInToken} size={180} marginSize={2} title="Código de tu cita" />
          <span>Muestra este código al llegar.</span>
        </div>
      )}
      {payNotice && <Notice>El servicio de pago no está disponible temporalmente.</Notice>}
      <FormError message={refusal} />
      <div className="button-row">
        {confirmed && <Button onClick={() => setPayNotice(true)}>Pagar</Button>}
        {movable && <Button onClick={() => open('reschedule')}>Reprogramar</Button>}
        {confirmed && <Button className="secondary-button" onClick={() => open('cancel')}>Cancelar cita</Button>}
        <Button className="secondary-button" onClick={onBack}>Volver</Button>
      </div>
      {mode === 'cancel' && confirmed && (
        <Modal id="cancel-title" eyebrow="MIS CITAS" title="¿Cancelar esta cita?" busy={change.busy}
          onClose={() => open('view')}>
          <p>El horario quedará libre para otra persona.</p>
          <FormError message={change.error} />
          <div className="button-row">
            <Button disabled={change.busy} onClick={() => change.cancel(appointment.id)}>
              {change.busy ? 'Cancelando…' : 'Sí, cancelar'}
            </Button>
            <Button className="secondary-button" disabled={change.busy} onClick={() => open('view')}>No</Button>
          </div>
        </Modal>
      )}
    </section>
  )
}
