import Button from './Button'
import {
  clinicCancellationNotice, isNotAttended, isUpcoming, needsNewTime, NOT_ATTENDED_NOTICE, statusLabel,
} from '../../utils/appointmentStatus'
import { formatDay, formatTime } from '../../utils/clinicTime'
import type { Appointment } from '../../types/booking'

interface AppointmentListProps {
  title: string
  appointments: Appointment[]
  onSelect: (id: string) => void
  onReschedule: (id: string) => void
}

export default function AppointmentList({ title, appointments, onSelect, onReschedule }: AppointmentListProps) {
  if (appointments.length === 0) return null
  return (
    <section className="profile-overview">
      <h2>{title}</h2>
      <ul className="booking-options">
        {appointments.map((appointment) => (
          <li key={appointment.id}>
            <Button className="booking-option" onClick={() => onSelect(appointment.id)}>
              <strong>{formatDay(appointment.startAt)}, {formatTime(appointment.startAt)}</strong>
              <span>{appointment.serviceName} con {appointment.specialistName}</span>
              <span>{statusLabel(appointment.status)}{needsNewTime(appointment) && ' · Requiere reprogramación'}</span>
            </Button>
            {appointment.clinicCancellation && (
              <p className="reschedule-warning">{clinicCancellationNotice(appointment)}</p>
            )}
            {(isNotAttended(appointment)
              || (needsNewTime(appointment) && isUpcoming(appointment))) && (
              <>
                <p className="reschedule-warning">
                  {isNotAttended(appointment) ? NOT_ATTENDED_NOTICE
                    : 'Tu cita necesita reprogramarse por un cambio en la agenda.'}
                </p>
                <Button onClick={() => onReschedule(appointment.id)}>Reprogramar</Button>
              </>
            )}
          </li>
        ))}
      </ul>
    </section>
  )
}
