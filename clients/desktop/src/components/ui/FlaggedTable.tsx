import type { FlaggedAppointment } from '../../types/appointment'
import { dayInClinic, formatTime } from '../../utils/clinicTime'
import Button from './Button'

interface FlaggedTableProps {
  appointments: FlaggedAppointment[]
  onReschedule: (appointment: FlaggedAppointment) => void
  onCancel: (appointment: FlaggedAppointment) => void
}

export default function FlaggedTable({ appointments, onReschedule, onCancel }: FlaggedTableProps) {
  return (
    <div className="table-wrap">
      <table className="data-table">
        <caption className="visually-hidden">Citas que requieren reprogramación</caption>
        <thead>
          <tr>
            <th scope="col">Fecha</th>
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
              <td className="mono">{dayInClinic(appointment.startAt)} {formatTime(appointment.startAt)}</td>
              <td>{appointment.patientName ?? '—'}</td>
              <td>{appointment.specialistName ?? '—'}</td>
              <td>{appointment.serviceName ?? '—'}</td>
              <td>Requiere reprogramación</td>
              <td className="row-actions">
                <Button className="btn btn-small" onClick={() => onReschedule(appointment)}
                  aria-label={`Reprogramar: ${appointment.patientName ?? 'cita'}`}>Reprogramar</Button>
                <Button className="btn btn-small" onClick={() => onCancel(appointment)}
                  aria-label={`Cancelar: ${appointment.patientName ?? 'cita'}`}>Cancelar</Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
