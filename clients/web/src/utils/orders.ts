import type { OrderStatus } from '../types/order'
import { BookingError, bookingMessage } from './bookingError'

const EXAMS: Record<string, string> = {
  VISUAL_FIELD: 'Campo visual',
  MACULA_OCT: 'OCT de mácula',
  OPTIC_NERVE_OCT: 'OCT de nervio óptico',
  CORNEAL_TOPOGRAPHY: 'Topografía corneal',
  FUNDUS_PHOTOGRAPHY: 'Retinografía',
  OCULAR_ULTRASOUND: 'Ecografía ocular',
  OTHER: 'Otro examen',
}

export const ORDER_STATUS: Record<OrderStatus, string> = {
  ISSUED: 'Pendiente de su resultado',
  UPLOADED: 'Enviada, en revisión',
  RETURNED: 'Devuelta: envíe otro resultado',
  REVIEWED: 'Revisada por el oftalmólogo',
  CANCELLED: 'Anulada',
}

export const orderName = (order: { type: string, examCode: string | null }) =>
  order.type === 'REFERRAL' ? 'Derivación externa' : EXAMS[order.examCode ?? ''] ?? 'Examen'

export const MAX_FILES = 5
const MAX_BYTES = 10 * 1024 * 1024
export const FILE_TYPES = ['application/pdf', 'image/jpeg', 'image/png']

/** Why the file cannot be sent, or null when it can. */
export function fileProblem(file: File): string | null {
  if (!FILE_TYPES.includes(file.type)) return 'Solo se aceptan archivos PDF, JPG o PNG.'
  if (file.size === 0 || file.size > MAX_BYTES) return 'El archivo debe pesar máximo 10 MB.'
  return null
}

export function orderMessage(error: unknown): string {
  if (error instanceof BookingError && error.status === 409) {
    return 'El archivo no es válido o la orden cambió. Revísela e intente de nuevo.'
  }
  if (error instanceof BookingError && error.status === 404) return 'No encontramos la orden.'
  return bookingMessage(error, 'load')
}
