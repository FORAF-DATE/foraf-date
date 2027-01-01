import { ORDERS_STREAM } from '../../shared/bridge'
import type { NewOrder, Order } from '../types/order'
import { ApiProblemError } from '../utils/errors'
import { apiRequest, exchange } from './apiClient'
import { followAgenda } from './liveUpdates'

const service = 'orders' as const

export function readPendingOrders(): Promise<Order[]> {
  return apiRequest({ service, method: 'GET', path: 'orders/pending-review' })
}

export function readPatientOrders(patientId: string): Promise<Order[]> {
  return apiRequest({ service, method: 'GET', path: `orders/patients/${patientId}` })
}

/** `key` is the same for every attempt to issue one order, so it is issued once. */
export function issueOrder(order: NewOrder, key: string): Promise<Order> {
  return apiRequest({ service, method: 'POST', path: 'orders', body: order, idempotencyKey: key })
}

export function cancelOrder(id: string, reason: string): Promise<Order> {
  return apiRequest({ service, method: 'PATCH', path: `orders/${id}/cancel`, body: { reason } })
}

/** `version` is the one of the result that was looked at. */
export function returnOrder(id: string, reason: string, version: number): Promise<Order> {
  return apiRequest({ service, method: 'PATCH', path: `orders/${id}/return`, body: { reason, version } })
}

export function reviewOrder(id: string, version: number): Promise<Order> {
  return apiRequest({ service, method: 'PATCH', path: `orders/${id}/review`, body: { version } })
}

/** In Electron the main process opens the file; in browser development a new tab does. */
export async function openResultFile(orderId: string, fileId: string): Promise<void> {
  const bridge = window.staffFiles
  if (!bridge) {
    const { url } = await apiRequest<{ url: string }>({ service, method: 'GET', path: `orders/${orderId}/files/${fileId}` })
    window.open(url, '_blank', 'noopener')
    return
  }
  const response = await exchange(() => bridge.open(orderId, fileId), () => Promise.reject(new Error('unused')))
  if (!response.ok) throw new ApiProblemError(response.status)
}

export function followOrders(onChange: () => void): () => void {
  return followAgenda(ORDERS_STREAM, onChange)
}
