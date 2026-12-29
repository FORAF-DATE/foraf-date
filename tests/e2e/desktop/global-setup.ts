import { staffCookie } from '../support/appointments'

const CATALOG_URL = process.env.E2E_CATALOG_URL || 'http://localhost:8083/api/v1'

/** A new database has no price, and without one administration and reception only get the price form. */
export default async function setPrice() {
  const headers = { 'Content-Type': 'application/json', 'X-Session-Request': '1', Cookie: await staffCookie('ADMIN') }
  const url = `${CATALOG_URL}/catalog/price`
  const current = (await (await fetch(url, { headers })).json()) as { price: number }
  if (current.price > 0) return
  const saved = await fetch(url, { method: 'PUT', headers, body: JSON.stringify({ price: 25 }) })
  if (!saved.ok) throw new Error(`PUT ${url} answered ${saved.status}`)
}
