import { Capacitor } from '@capacitor/core'
import { apiRequest, resolveBaseUrl } from './apiClient'
import { watch } from './liveNotices'
import { saveReceiptFile } from './receiptFile'
import { nativeUpload } from './sessionRequest'
import type { OrderCheck, PatientOrder } from '../types/order'
import { BookingError } from '../utils/bookingError'

const ORDERS = resolveBaseUrl(import.meta.env.VITE_ORDERS_API_BASE_URL, '/api/v1/orders')

async function send(url: string, options?: RequestInit): Promise<Response> {
  const response = await apiRequest(url, options).catch(() => {
    throw new BookingError(0)
  })
  if (!response.ok) throw new BookingError(response.status)
  return response
}

const read = async <T>(url: string, options?: RequestInit) => await (await send(url, options)).json() as T

const fileUrl = (orderId: string) => `${ORDERS}/${encodeURIComponent(orderId)}/files`

export const getMyOrders = () => read<PatientOrder[]>(`${ORDERS}/me`)

export const checkOrder = (code: string) => read<OrderCheck>(`${ORDERS}/verify/${encodeURIComponent(code)}`)

export const saveOrderPdf = (orderId: string) =>
  saveReceiptFile(`${ORDERS}/${encodeURIComponent(orderId)}/pdf`, `orden-${orderId}.pdf`)

function base64Of(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result).split(',')[1] ?? '')
    reader.onerror = () => reject(new BookingError(0))
    reader.readAsDataURL(file)
  })
}

/** Straight to storage through a link that only accepts this type and size; no session travels with it. */
async function store(url: string, file: File) {
  const status = await (Capacitor.isNativePlatform()
    ? base64Of(file).then((data) => nativeUpload(url, file.type, data))
    : fetch(url, { method: 'PUT', body: file, headers: { 'Content-Type': file.type } }).then((done) => done.status))
    .catch(() => {
      throw new BookingError(0)
    })
  if (status >= 300) throw new BookingError(status)
}

/** Announces the file, sends it and confirms it; the server checks its content then. */
export async function uploadResult(orderId: string, file: File): Promise<void> {
  const link = await read<{ fileId: string, uploadUrl: string }>(fileUrl(orderId), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ fileName: file.name, contentType: file.type, sizeBytes: file.size }),
  })
  await store(link.uploadUrl, file)
  await send(`${fileUrl(orderId)}/${link.fileId}/confirm`, { method: 'POST' })
}

export async function removeResult(orderId: string, fileId: string): Promise<void> {
  await send(`${fileUrl(orderId)}/${encodeURIComponent(fileId)}`, { method: 'DELETE' })
}

export function watchOrders(onChange: () => void): () => void {
  return watch(`${ORDERS}/stream`, 'orders-changed', onChange)
}
