import { staffCookie } from './appointments'

export const ORDERS_URL = process.env.E2E_CORD_URL || 'http://localhost:8087/api/v1/orders'
const DOCUMENT = Buffer.from('%PDF-1.4\n% E2E result\n%%EOF\n')

/** A small PDF, as a patient's result file. */
export const resultFile = (name = 'resultado.pdf') => ({ name, mimeType: 'application/pdf', buffer: DOCUMENT })

async function send<T>(url: string, method: string, cookie: string, body?: unknown,
  headers: Record<string, string> = {}): Promise<T> {
  const response = await fetch(url, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1', Cookie: cookie, ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) throw new Error(`${method} ${url} answered ${response.status}`)
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

/** Uploads a result as the patient of the order: asks for the address, sends the file there and confirms it. */
export async function uploadResult(patientCookie: string, orderId: string) {
  const file = resultFile()
  const ticket = await send<{ fileId: string; uploadUrl: string }>(
    `${ORDERS_URL}/${orderId}/files`, 'POST', patientCookie,
    { fileName: file.name, contentType: file.mimeType, sizeBytes: file.buffer.length })
  const stored = await fetch(ticket.uploadUrl, {
    method: 'PUT', headers: { 'Content-Type': file.mimeType }, body: new Uint8Array(file.buffer),
  })
  if (!stored.ok) throw new Error(`Upload answered ${stored.status}`)
  await send(`${ORDERS_URL}/${orderId}/files/${ticket.fileId}/confirm`, 'POST', patientCookie)
}

export const patientOrders = (patientCookie: string) =>
  send<{ id: string; status: string }[]>(`${ORDERS_URL}/me`, 'GET', patientCookie)

/** Issues an exam order in a consultation in progress, as its ophthalmologist. */
export async function issueExam(appointmentId: string, description: string) {
  return send<{ id: string }>(ORDERS_URL, 'POST', await staffCookie('OPHTHALMOLOGIST_2'),
    { appointmentId, type: 'EXAM', examCode: 'VISUAL_FIELD', description },
    { 'Idempotency-Key': `e2e-${appointmentId}` })
}

export async function reviewOrder(orderId: string) {
  const cookie = await staffCookie('OPHTHALMOLOGIST_2')
  const order = await send<{ version: number }>(`${ORDERS_URL}/${orderId}`, 'GET', cookie)
  await send(`${ORDERS_URL}/${orderId}/review`, 'PATCH', cookie, { version: order.version })
}
