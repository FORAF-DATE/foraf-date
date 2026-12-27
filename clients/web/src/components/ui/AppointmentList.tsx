import Button from './Button'
import Notice from './Notice'
import { isUpcoming, statusLabel } from '../../utils/appointmentStatus'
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
              <span>{statusLabel(appointment.status)}{appointment.needsReschedule && ' · Requiere reprogramación'}</span>
            </Button>
            {appointment.needsReschedule && appointment.status === 'CONFIRMED' && isUpcoming(appointment) && (
              <>
                <Notice>Tu cita necesita reprogramarse por un cambio en la agenda.</Notice>
                <Button onClick={() => onReschedule(appointment.id)}>Reprogramar</Button>
              </>
            )}
          </li>
        ))}
      </ul>
    </section>
  )
}
