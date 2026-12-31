const LABELS: Record<string, string> = {
  HELD: 'Pendiente de pago',
  CONFIRMED: 'Confirmada',
  CHECKED_IN: 'En sala de espera',
  IN_CONSULTATION: 'En consulta',
  COMPLETED: 'Atendida',
  CANCELLED: 'Cancelada',
  EXPIRED: 'Vencida',
  NO_SHOW: 'No asistió',
  NOT_ATTENDED: 'No atendida',
}

export const appointmentStatusLabel = (status: string) => LABELS[status] ?? status
