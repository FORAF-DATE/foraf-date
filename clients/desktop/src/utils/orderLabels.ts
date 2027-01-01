import type { Order, OrderStatus } from '../types/order'
import { ApiProblemError } from './errors'

export const EXAMS: [string, string][] = [
  ['VISUAL_FIELD', 'Campo visual'],
  ['MACULA_OCT', 'OCT de mácula'],
  ['OPTIC_NERVE_OCT', 'OCT de nervio óptico'],
  ['CORNEAL_TOPOGRAPHY', 'Topografía corneal'],
  ['FUNDUS_PHOTOGRAPHY', 'Retinografía'],
  ['OCULAR_ULTRASOUND', 'Ecografía ocular'],
  ['OTHER', 'Otro examen'],
]

const STATUS: Record<OrderStatus, string> = {
  ISSUED: 'Esperando resultados',
  UPLOADED: 'Por revisar',
  RETURNED: 'Devuelta al paciente',
  REVIEWED: 'Revisada',
  CANCELLED: 'Anulada',
}

export const orderStatusLabel = (status: OrderStatus) => STATUS[status]

export function orderName(order: Order): string {
  if (order.type === 'REFERRAL') return 'Derivación externa'
  return EXAMS.find(([code]) => code === order.examCode)?.[1] ?? 'Examen'
}

/** The message for an order that could not be issued or changed. */
export function orderSaveMessage(error: unknown): string {
  if (error instanceof ApiProblemError) {
    if (error.status === 403) return 'No atiende a este paciente.'
    if (error.status === 409) {
      if (/consultation/i.test(error.detail ?? '')) return 'La orden solo se emite mientras la consulta está en curso.'
      return 'La orden cambió en otra pantalla. Revísela de nuevo.'
    }
    if (error.status === 503) return 'Un servicio no está disponible. Intente en unos minutos.'
  }
  return 'No se pudo completar. Intente nuevamente.'
}
