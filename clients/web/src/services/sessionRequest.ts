import { Capacitor, CapacitorHttp } from '@capacitor/core'
import { resolveNativeApiBase } from '../config/nativeApi'

export async function sessionRequest(url: string, options: RequestInit = {}): Promise<Response> {
  const headers = new Headers(options.headers)
  if (options.method && options.method !== 'GET') headers.set('X-Session-Request', '1')
  if (!Capacitor.isNativePlatform()) {
    return fetch(url, { ...options, headers: Object.fromEntries(headers.entries()), credentials: 'include' })
  }
  // Without it Android labels a request that has no body as a form, which the services reject.
  if (options.method && options.method !== 'GET') headers.set('Content-Type', 'application/json')
  const result = await CapacitorHttp.request({
    url: new URL(url, resolveNativeApiBase(url)).toString(),
    method: options.method ?? 'GET',
    headers: Object.fromEntries(headers.entries()),
    data: typeof options.body === 'string' ? JSON.parse(options.body) : undefined,
    disableRedirects: true,
    connectTimeout: 5000,
    // A payment waits for the gateway too, so giving up early would report a working service as unavailable.
    readTimeout: url.includes('/api/v1/payments') ? 30000 : 10000,
  })
  // Only `application/json` arrives parsed; other bodies, such as `application/problem+json`, arrive as text.
  const body = typeof result.data === 'string' ? result.data : JSON.stringify(result.data ?? null)
  return new Response(result.status === 204 ? null : body, {
    status: result.status,
  })
}

/** Sends a file to a storage link from the Android app: the native layer takes it as base64 and is not bound by CORS. */
export async function nativeUpload(url: string, contentType: string, base64: string): Promise<number> {
  const result = await CapacitorHttp.request({
    url, method: 'PUT', headers: { 'Content-Type': contentType }, data: base64, dataType: 'file',
    connectTimeout: 5000, readTimeout: 60000,
  })
  return result.status
}

/** A binary response in the Android app, where the native layer hands it over as base64. */
export async function nativeFile(url: string): Promise<{ status: number; base64: string }> {
  const result = await CapacitorHttp.get({
    url: new URL(url, resolveNativeApiBase(url)).toString(),
    responseType: 'blob',
    disableRedirects: true,
    connectTimeout: 5000,
    readTimeout: 30000,
  })
  return { status: result.status, base64: String(result.data) }
}
