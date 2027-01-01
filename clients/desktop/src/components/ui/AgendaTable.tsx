import type { BoardAppointment } from '../../types/appointment'
import { appointmentStatusLabel } from '../../utils/appointmentStatus'
import { formatTime } from '../../utils/clinicTime'
import Button from './Button'

export type AgendaAction = 'checkIn' | 'reschedule' | 'notAttended' | 'left' | 'start' | 'complete' | 'record' | 'cancel'

type Actions = Record<string, [AgendaAction, string][]>

const RECEPTION: Actions = {
  CONFIRMED: [['checkIn', 'Check-in'], ['reschedule', 'Reprogramar']],
  CHECKED_IN: [['notAttended', 'No atendida'], ['left', 'Se retiró']],
  NOT_ATTENDED: [['reschedule', 'Reprogramar'], ['cancel', 'Cancelar']],
}

/** What the specialist does with their own appointments. */
export const CONSULTATION: Actions = {
  CONFIRMED: [['record', 'Historia clínica']],
  CHECKED_IN: [['start', 'Iniciar consulta'], ['record', 'Historia clínica']],
  IN_CONSULTATION: [['record', 'Registrar consulta'], ['complete', 'Finalizar consulta']],
  COMPLETED: [['record', 'Historia clínica']],
}

/** Changes administration may authorize past the deadline. */
export const EXCEPTIONS: Actions = {
  CONFIRMED: [['reschedule', 'Reprogramar'], ['cancel', 'Cancelar']],
  NOT_ATTENDED: [['reschedule', 'Reprogramar'], ['cancel', 'Cancelar']],
}

interface AgendaTableProps {
  actions?: Actions
  appointments: BoardAppointment[]
  busy: boolean
  onAction: (action: AgendaAction, appointment: BoardAppointment) => void
}

const CLINIC_CANCELLATIONS = {
  SERVICE_DEACTIVATED: 'La clínica la canceló: el servicio ya no se ofrece.',
  NO_SPECIALIST: 'La clínica la canceló: no hay especialistas que la atiendan.',
}

export default function AgendaTable({ appointments, busy, onAction, actions = RECEPTION }: AgendaTableProps) {
  return (
    <div className="table-wrap">
      <table className="data-table">
        <caption className="visually-hidden">Citas del día</caption>
        <thead>
          <tr>
            <th scope="col">Hora</th>
            <th scope="col">Paciente</th>
            <th scope="col">Especialista</th>
            <th scope="col">Servicio</th>
            <th scope="col">Estado</th>
            <th scope="col"><span className="visually-hidden">Acciones</span></th>
          </tr>
        </thead>
        <tbody>
          {appointments.map((appointment) => (
            <tr key={appointment.id}>
              <td className="mono">{formatTime(appointment.startAt)}</td>
              <td>{appointment.patientName ?? '—'}</td>
              <td>{appointment.specialistName ?? '—'}</td>
              <td>{appointment.serviceName ?? '—'}</td>
              <td>
                {appointmentStatusLabel(appointment.status)}
                {appointment.status === 'NO_SHOW' && '. Debe crear una nueva cita.'}
                {appointment.needsReschedule && appointment.status === 'CONFIRMED' && ' · Requiere reprogramación'}
                {appointment.clinicCancellation && `. ${CLINIC_CANCELLATIONS[appointment.clinicCancellation]}`}
              </td>
              <td className="row-actions">
                {(actions[appointment.status] ?? [])
                  // A flagged appointment has to be moved before the patient can check in.
                  .filter(([action]) => action !== 'checkIn' || !appointment.needsReschedule)
                  .map(([action, label]) => (
                    <Button key={action} className="btn btn-small" disabled={busy}
                      aria-label={`${label}: ${appointment.patientName ?? formatTime(appointment.startAt)}`}
                      onClick={() => onAction(action, appointment)}>
                      {label}
                    </Button>
                  ))}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
