import type { Appointment } from '../types/booking'

const LABELS: Record<string, string> = {
  HELD: 'Pendiente de pago',
  CONFIRMED: 'Confirmada',
  CHECKED_IN: 'En sala de espera',
  IN_CONSULTATION: 'En consulta',
  COMPLETED: 'Atendida',
  CANCELLED: 'Cancelada',
  EXPIRED: 'Vencida',
  NO_SHOW: 'No asistió. Debe crear una nueva cita.',
  NOT_ATTENDED: 'No atendida',
}

const ACTIVE = ['CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION']

/** The clinic did not attend it, so the patient still has to choose another time. */
export const isNotAttended = (appointment: Appointment) => appointment.status === 'NOT_ATTENDED'

export const NOT_ATTENDED_NOTICE = 'No pudimos atenderte. Elige un nuevo horario o cancela la cita.'

export const statusLabel = (status: string) => LABELS[status] ?? status

/** Still to happen or happening: not over, and not cancelled or closed. */
export const isUpcoming = (appointment: Appointment) =>
  ACTIVE.includes(appointment.status) && Date.parse(appointment.endAt) > Date.now()
