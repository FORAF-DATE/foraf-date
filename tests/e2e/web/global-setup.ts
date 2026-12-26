import type { FullConfig } from '@playwright/test'

// One endpoint of each service the journeys use, asked through the site as the browser would.
const ENDPOINTS = ['/api/auth/patients/me', '/api/patients/me', '/api/v1/appointments/me']
const DEADLINE_MS = 120_000

/**
 * Waits until MS-Auth, MS-Patients and MS-Appointments answer. Without a session both reply 401; while one is still starting the
 * proxy replies with a 5xx, which made the first run after `docker compose up` fail.
 */
export default async function waitForServices(config: FullConfig) {
  const { baseURL } = config.projects[0].use
  const deadline = Date.now() + DEADLINE_MS
  for (const endpoint of ENDPOINTS) {
    const url = new URL(endpoint, baseURL)
    let status: number | string = 'no answer'
    for (;;) {
      try {
        status = (await fetch(url, { signal: AbortSignal.timeout(5000) })).status
        if (status < 500) break
      } catch (error) {
        status = String(error)
      }
      if (Date.now() > deadline) throw new Error(`${url} is not ready after ${DEADLINE_MS / 1000}s: ${status}`)
      await new Promise((resolve) => setTimeout(resolve, 1000))
    }
  }
}
