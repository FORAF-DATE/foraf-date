import type { Appointment } from '../types/booking'

const LABELS: Record<string, string> = {
  CONFIRMED: 'Confirmada',
  CHECKED_IN: 'En sala de espera',
  IN_CONSULTATION: 'En consulta',
  COMPLETED: 'Atendida',
  CANCELLED: 'Cancelada',
  NO_SHOW: 'No asistió',
  NOT_ATTENDED: 'No atendida',
}

const ACTIVE = ['CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION']

export const statusLabel = (status: string) => LABELS[status] ?? status

/** Still to happen or happening: not over, and not cancelled or closed. */
export const isUpcoming = (appointment: Appointment) =>
  ACTIVE.includes(appointment.status) && Date.parse(appointment.endAt) > Date.now()
