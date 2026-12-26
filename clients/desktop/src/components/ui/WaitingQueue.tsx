import type { BoardAppointment } from '../../types/appointment'
import { formatTime } from '../../utils/clinicTime'

interface WaitingQueueProps {
  waiting: (BoardAppointment & { checkedInAt: string })[]
}

/** The patients who arrived and are still waiting, first come first. */
export default function WaitingQueue({ waiting }: WaitingQueueProps) {
  return (
    <section className="waiting-queue" aria-labelledby="waiting-title">
      <h2 id="waiting-title">Fila de espera</h2>
      {waiting.length === 0 ? <p className="field-hint">Nadie está esperando.</p> : (
        <ol>
          {waiting.map((appointment) => (
            <li key={appointment.id}>
              <strong>{appointment.patientName ?? '—'}</strong>
              <span>
                Llegó {formatTime(appointment.checkedInAt)} · cita {formatTime(appointment.startAt)}
                {appointment.specialistName && ` · ${appointment.specialistName}`}
              </span>
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}
