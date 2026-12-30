import type { Hold } from '../../types/booking'

/** Said before booking or paying, when the appointment is already past the time to change it. */
export default function NoChangeWarning({ hold }: { hold: Hold }) {
  if (!hold.deadlinePassed) return null
  return (
    <p className="reschedule-warning">
      Esta cita es en menos de {hold.changeDeadlineHours} horas: no podrás cancelarla ni reprogramarla.
    </p>
  )
}
