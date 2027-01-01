/** The services that do not answer on MS-Auth's port. */
const LOCAL_PORTS: [string, number][] = [
  ['/api/patients', 8081],
  ['/api/v1/services', 8083],
  ['/api/v1/appointments', 8084],
  ['/api/v1/payments', 8085],
  ['/api/v1/records', 8086],
  ['/api/v1/orders', 8087],
]

/**
 * Where a request leaves from when the app runs inside the Android wrapper.
 *
 * A bundled app runs on localhost and reaches the emulator host; an app that loads the web from
 * a server must send its requests to that same server, which proxies the API.
 */
export function resolveNativeApiBase(url: string): string {
  const service = LOCAL_PORTS.find(([path]) => url.startsWith(path))
  const localPort = service ? service[1] : 8080
  return window.location.hostname === 'localhost' ? `http://10.0.2.2:${localPort}` : window.location.origin
}
