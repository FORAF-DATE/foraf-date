/**
 * Where a request leaves from when the app runs inside the Android wrapper.
 *
 * A bundled app runs on localhost and reaches the emulator host; an app that loads the web from
 * a server must send its requests to that same server, which proxies the API.
 */
export function resolveNativeApiBase(url: string): string {
  const localPort = url.startsWith('/api/patients') ? 8081 : 8080
  return window.location.hostname === 'localhost' ? `http://10.0.2.2:${localPort}` : window.location.origin
}
