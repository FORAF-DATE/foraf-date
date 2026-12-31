import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import PaymentSection from './PaymentSection'
import { PAYMENT_MESSAGES, paymentLabel } from '../../utils/paymentMessages'
import { QRCodeSVG } from 'qrcode.react'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Modal from '../../components/ui/Modal'
import { useBackToSpecialists } from '../../hooks/useBackToSpecialists'
import { useKept } from '../../hooks/useKept'
import { useWhenPaid } from '../../hooks/useWhenPaid'
import { useLoaded } from '../../hooks/useLoaded'
import { getPaymentOfAppointment } from '../../services/paymentService'
import { placedLabel } from '../../utils/moneyStatus'
import { useAppointmentChange } from '../../hooks/useAppointmentChange'
import { deadlineMessage, MAX_RESCHEDULES_MESSAGE } from '../../utils/bookingError'
import {
  clinicCancellationNotice, isNotAttended, isUpcoming, NOT_ATTENDED_NOTICE, statusLabel,
} from '../../utils/appointmentStatus'
import { formatDay, formatTime } from '../../utils/clinicTime'
import type { Appointment } from '../../types/booking'
import RescheduleSection from './RescheduleSection'

interface AppointmentDetailProps {
  appointment: Appointment
  rescheduling: boolean
  onBack: () => void
  onChanged: (message: string) => void
  onSessionLost: () => void
  /** Where to go after giving up the payment of a slot just taken; otherwise the list. */
  onPaymentCancelled?: () => void
}

/** One appointment with its check-in code and what can still be done with it. */
export default function AppointmentDetail({ appointment, rescheduling, onBack, onChanged, onSessionLost, onPaymentCancelled }: AppointmentDetailProps) {
  const navigate = useNavigate()
  // Where it was paid; without that answer the status alone is shown.
  const { paymentStatus } = appointment
  // Nothing was charged while it is pending or given up, so there is no payment to ask for.
  const charged = paymentStatus && paymentStatus !== 'PENDING' && paymentStatus !== 'CANCELLED'
  const paid = useLoaded(charged ? `${appointment.id}-${paymentStatus}` : null,
    () => getPaymentOfAppointment(appointment.id).catch(() => null), onSessionLost)
  const method = paid.data?.method
  const payment = method && (paymentStatus === 'PAID' || paymentStatus === 'REFUNDED')
    ? placedLabel(paymentStatus, method, 'Pagada') : paymentLabel(paymentStatus)
  // The live update may show the confirmed appointment before the payment form reports it.
  const [wasHeld] = useState(appointment.status === 'HELD')
  useBackToSpecialists(appointment, wasHeld)
  useWhenPaid(wasHeld && appointment.status === 'CONFIRMED', () => onChanged(PAYMENT_MESSAGES.approved))
  // Only the reschedule survives a reload: a question to confirm a cancellation has to be asked again.
  const [moving, setMoving] = useKept(`moving:${appointment.id}`,
    rescheduling && !appointment.deadlinePassed && !appointment.reschedulesExhausted)
  const [cancelling, setCancelling] = useState(false)
  const mode = moving ? 'reschedule' : cancelling ? 'cancel' : 'view'
  const setMode = (next: 'view' | 'cancel' | 'reschedule') => {
    setMoving(next === 'reschedule')
    setCancelling(next === 'cancel')
  }
  // Pressing a change the clinic rules no longer allow explains why instead of opening it.
  const blocked = {
    cancel: appointment.deadlinePassed ? deadlineMessage(appointment.changeDeadlineHours) : '',
    reschedule: appointment.deadlinePassed ? deadlineMessage(appointment.changeDeadlineHours)
      : appointment.reschedulesExhausted ? MAX_RESCHEDULES_MESSAGE : '',
  }
  const [refusal, setRefusal] = useState(rescheduling ? blocked.reschedule : '')
  const change = useAppointmentChange((message) => { setMode('view'); onChanged(message) }, onSessionLost,
    appointment.changeDeadlineHours)
  const open = (next: 'view' | 'cancel' | 'reschedule') => {
    change.setError('')
    const reason = next === 'view' ? '' : blocked[next]
    setRefusal(reason)
    if (!reason) setMode(next)
  }
  const confirmed = appointment.status === 'CONFIRMED' && isUpcoming(appointment)
  // The clinic did not attend it, so it can be given a new time or given up.
  const movable = confirmed || isNotAttended(appointment)

  if (mode === 'reschedule' && movable) {
    return (
      <RescheduleSection appointment={appointment} busy={change.busy} error={change.error}
        onError={change.setError} onClose={() => open('view')} onSessionLost={onSessionLost}
        onConfirm={(specialistId, startAt) => change.reschedule(appointment.id, specialistId, startAt)} />
    )
  }

  if (appointment.status === 'HELD') {
    const hold = {
      id: appointment.id,
      startAt: appointment.startAt,
      secondsToConfirm: appointment.holdSecondsLeft ?? 0,
      deadlinePassed: appointment.deadlinePassed,
      changeDeadlineHours: appointment.changeDeadlineHours,
      requestedAt: { monotonic: performance.now(), wall: Date.now() },
    }
    return (
      <PaymentSection hold={hold} serviceName={appointment.serviceName} specialistName={appointment.specialistName}
        onSessionLost={onSessionLost} onLeave={() => { onChanged(''); onBack() }}
        onCancelled={onPaymentCancelled}
        onPaid={() => onChanged(PAYMENT_MESSAGES.approved)}
        onTryAgain={() => navigate(PATHS.booking)} />
    )
  }

  return (
    <section className="profile-overview">
      <h2>{appointment.serviceName}</h2>
      <p>{appointment.specialistName}</p>
      <p>{formatDay(appointment.startAt)}, {formatTime(appointment.startAt)}</p>
      <p>Estado: {statusLabel(appointment.status)}</p>
      {method === 'COUNTER' && <p>Cita generada en la clínica</p>}
      {payment && <p>Pago: {payment}</p>}
      {appointment.needsReschedule && confirmed && (
        <p className="reschedule-warning">Tu cita necesita reprogramarse por un cambio en la agenda.</p>
      )}
      {appointment.clinicCancellation && (
        <p className="reschedule-warning">{clinicCancellationNotice(appointment)}</p>
      )}
      {isNotAttended(appointment) && <p className="reschedule-warning">{NOT_ATTENDED_NOTICE}</p>}
      {confirmed && !appointment.needsReschedule && appointment.checkInToken && (
        <div className="appointment-qr">
          <QRCodeSVG value={appointment.checkInToken} size={180} marginSize={2} title="Código de tu cita" />
          <span>Muestra este código al llegar.</span>
        </div>
      )}
      <FormError message={refusal} />
      <div className="button-row">
        {movable && <Button onClick={() => open('reschedule')}>Reprogramar</Button>}
        {movable && <Button className="secondary-button" onClick={() => open('cancel')}>Cancelar cita</Button>}
        <Button className="secondary-button" onClick={onBack}>Volver</Button>
      </div>
      {mode === 'cancel' && movable && (
        <Modal id="cancel-title" eyebrow="MIS CITAS" title="¿Cancelar esta cita?" busy={change.busy}
          onClose={() => open('view')}>
          <p>{!isNotAttended(appointment) ? 'El horario quedará libre para otra persona.'
            : method === 'COUNTER' ? 'Podrás retirar tu dinero en recepción.'
              : 'Si ya pagaste, el dinero volverá a tu tarjeta.'}</p>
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
