import { Capacitor, CapacitorHttp } from '@capacitor/core'

export async function sessionRequest(url: string, options: RequestInit = {}): Promise<Response> {
  const headers = new Headers(options.headers)
  if (options.method && options.method !== 'GET') headers.set('X-Session-Request', '1')
  if (!Capacitor.isNativePlatform()) {
    return fetch(url, { ...options, headers: Object.fromEntries(headers.entries()), credentials: 'include' })
  }
  // A bundled app runs on localhost and reaches the emulator host; an app that loads the web
  // from a server must send its requests to that same server, which proxies the API.
  const localPort = url.startsWith('/api/patients') ? 8081 : 8080
  const apiBase = window.location.hostname === 'localhost'
    ? `http://10.0.2.2:${localPort}`
    : window.location.origin
  const result = await CapacitorHttp.request({
    url: new URL(url, apiBase).toString(),
    method: options.method ?? 'GET',
    headers: Object.fromEntries(headers.entries()),
    data: typeof options.body === 'string' ? JSON.parse(options.body) : undefined,
    disableRedirects: true,
    connectTimeout: 5000,
    readTimeout: 10000,
  })
  return new Response(result.status === 204 ? null : JSON.stringify(result.data ?? null), {
    status: result.status,
  })
}
