import { expect } from '@playwright/test'
import { randomInt, randomUUID } from 'node:crypto'

// The services are also called directly, to prepare each journey's own data.
const AUTH_URL = process.env.E2E_AUTH_URL || 'http://localhost:8080/api/auth'
const PATIENTS_URL = process.env.E2E_PATIENTS_URL || 'http://localhost:8081/api/patients'
const MEDP_URL = process.env.E2E_MEDP_URL || 'http://localhost:8082/api/v1/medical-professionals'
const CATALOG_URL = process.env.E2E_CATALOG_URL || 'http://localhost:8083/api/v1'
export const APPT_URL = process.env.E2E_APPT_URL || 'http://localhost:8084/api/v1/appointments'
// Fixed id of the GENERAL specialty, seeded by MS-Service-Catalog.
const GENERAL_SPECIALTY_ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e01'
export const PATIENT_PASSWORD = 'Example e2e password 42'

export interface Service { id: string; name: string; active: boolean; specialtyId: string }
export interface Specialist { id: string; fullName: string }
export interface Patient { id: string; username: string; fullName: string; identificationNumber: string; cookie: string }
export interface Slot { start: string }

async function request<T>(url: string, method: string, cookie: string, body?: unknown,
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

async function signIn(path: string, credentials: { username: string; password: string }) {
  const response = await fetch(`${AUTH_URL}/${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1' },
    body: JSON.stringify(credentials),
  })
  if (!response.ok) throw new Error(`Sign-in through ${path} answered ${response.status}`)
  return response.headers.getSetCookie()[0].split(';')[0]
}

export function staffAccount(role: 'ADMIN' | 'RECEPTIONIST' | 'OPHTHALMOLOGIST_2') {
  const password = process.env[`AUTH_SEED_${role}_PASSWORD`]
  if (!password) throw new Error(`Set AUTH_SEED_${role}_PASSWORD to the password MS-Auth seeded`)
  const defaults = { ADMIN: 'admin.test', RECEPTIONIST: 'receptionist.test', OPHTHALMOLOGIST_2: 'ophthalmologist2.test' }
  return { username: process.env[`AUTH_SEED_${role}_USERNAME`] || defaults[role], password }
}

export const staffCookie = (role: Parameters<typeof staffAccount>[0]) => signIn('staff/login', staffAccount(role))

/** Letters only, as patient and specialist names require. */
export const uniqueName = (prefix: string) =>
  `${prefix} ${Array.from({ length: 8 }, () => String.fromCharCode(97 + randomInt(26))).join('')}`

export async function generalService(cookie: string): Promise<Service> {
  const services = await request<Service[]>(`${CATALOG_URL}/services`, 'GET', cookie)
  const found = services.find((service) => service.active && service.specialtyId === GENERAL_SPECIALTY_ID)
  if (!found) throw new Error('No active seeded service of the general specialty')
  return found
}

function cedula() {
  const firstNine = `17${String(randomInt(10_000_000)).padStart(7, '0')}`
  const sum = [...firstNine].reduce((total, digit, position) => {
    const weighted = Number(digit) * (position % 2 === 0 ? 2 : 1)
    return total + (weighted > 9 ? weighted - 9 : weighted)
  }, 0)
  return `${firstNine}${(10 - (sum % 10)) % 10}`
}

/** A new patient account; with a profile unless the journey is about not having one. */
export async function newPatient(withProfile = true): Promise<Patient> {
  const username = `e2eappt${Date.now().toString(36)}${randomInt(10_000)}`
  const password = PATIENT_PASSWORD
  await request(`${AUTH_URL}/patients/registration`, 'POST', '',
    { username, password, passwordConfirmation: password })
  const cookie = await signIn('patients/login', { username, password })
  const token = cookie.slice(cookie.indexOf('=') + 1)
  const id = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString()).sub as string
  const patient = { id, username, cookie, fullName: uniqueName('Paciente'), identificationNumber: cedula() }
  if (withProfile) {
    await request(PATIENTS_URL, 'POST', cookie, {
      fullName: patient.fullName,
      identificationNumber: patient.identificationNumber,
      birthDate: '1990-01-01',
      mobileNumber: '0900000000',
      contactEmail: `foraf.e2e+${username}@gmail.com`,
      address: 'Prueba E2E',
    })
  }
  return patient
}

export const clinicHours = (cookie: string) =>
  request<{ opening: string; closing: string }>(`${MEDP_URL}/clinic-hours`, 'GET', cookie)

/** Every weekday of the clinic's working hours, so that a journey finds a time. */
export async function openWeek(cookie: string, specialistId: string) {
  const { opening, closing } = await clinicHours(cookie)
  return request(`${MEDP_URL}/specialists/${specialistId}/schedules`, 'PUT', cookie, {
    schedules: [1, 2, 3, 4, 5].map((dayOfWeek) => ({ dayOfWeek, startTime: opening, endTime: closing })),
  })
}

/**
 * Check-in needs an appointment a few hours away at most, and the clinic only attends on weekdays within its hours:
 * journeys that check in can run from three hours before it opens to two hours before it closes, clinic time.
 */
export async function canCheckInNow(): Promise<boolean> {
  const { opening, closing } = await clinicHours(await staffCookie('ADMIN'))
  const now = new Intl.DateTimeFormat('en-GB', { timeZone: 'America/Guayaquil', weekday: 'short', hour: '2-digit', hourCycle: 'h23' })
    .formatToParts(new Date())
  const part = (type: string) => now.find((item) => item.type === type)?.value ?? ''
  const hour = Number(part('hour'))
  return !['Sat', 'Sun'].includes(part('weekday')) && hour >= Number(opening.slice(0, 2)) - 3
    && hour < Number(closing.slice(0, 2)) - 2
}

/** The catalog learns about a new specialist through an event, so booking is possible a moment later. */
async function awaitBookable(cookie: string, serviceId: string, specialistId: string) {
  await expect.poll(async () => {
    const found = await request<Specialist[]>(`${APPT_URL}/specialists?serviceId=${serviceId}`, 'GET', cookie)
    return found.some((specialist) => specialist.id === specialistId)
  }, { timeout: 30_000 }).toBe(true)
}

/** A specialist of the journey's own. */
export async function newSpecialist(adminCookie: string, serviceId: string): Promise<Specialist> {
  const fullName = uniqueName('Doctor')
  const specialist = await request<Specialist>(`${MEDP_URL}/specialists`, 'POST', adminCookie, {
    authUserId: randomUUID(),
    fullName,
    professionalLicenseNumber: `E2E-${randomUUID().slice(0, 12)}`,
    specialtyIds: [GENERAL_SPECIALTY_ID],
  })
  await openWeek(adminCookie, specialist.id)
  await awaitBookable(adminCookie, serviceId, specialist.id)
  return { id: specialist.id, fullName }
}

/** The profile of the second seeded ophthalmologist, which no other journey edits. */
export async function ownSpecialist(adminCookie: string, serviceId: string): Promise<Specialist> {
  const cookie = await staffCookie('OPHTHALMOLOGIST_2')
  const me = await fetch(`${MEDP_URL}/specialists/me`, { headers: { Cookie: cookie } })
  const specialist = me.ok ? (await me.json()) as Specialist
    : await request<Specialist>(`${MEDP_URL}/specialists`, 'POST', cookie, {
      fullName: uniqueName('Doctor'),
      professionalLicenseNumber: `E2E-${randomUUID().slice(0, 12)}`,
      specialtyIds: [GENERAL_SPECIALTY_ID],
    })
  await openWeek(adminCookie, specialist.id)
  await awaitBookable(adminCookie, serviceId, specialist.id)
  return specialist
}

export const deactivate = (adminCookie: string, specialistId: string) =>
  request(`${MEDP_URL}/specialists/${specialistId}/status`, 'PATCH', adminCookie, { status: 'INACTIVE' })

export const blockSchedule = (adminCookie: string, specialistId: string, start: string) =>
  request(`${MEDP_URL}/specialists/${specialistId}/blocks`, 'POST', adminCookie, {
    blockType: 'ABSENCE',
    startAt: start,
    endAt: new Date(Date.parse(start) + 30 * 60_000).toISOString(),
    reason: 'E2E',
  })

export const clinicDate = (instant: string | number = Date.now()) =>
  new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Guayaquil' }).format(new Date(instant))

/** The date that many days ahead, or the Monday after when it falls on a weekend. */
export function daysFromToday(days: number): string {
  let instant = Date.now() + days * 86_400_000
  while ([0, 6].includes(new Date(`${clinicDate(instant)}T12:00:00Z`).getUTCDay())) instant += 86_400_000
  return clinicDate(instant)
}

export function freeSlots(cookie: string, specialistId: string, serviceId: string, from: string, to: string) {
  return request<Slot[]>(
    `${APPT_URL}/availability?specialistId=${specialistId}&serviceId=${serviceId}&from=${from}&to=${to}`,
    'GET', cookie)
}

/** Books and confirms the first free time of the given days, as the signed-in user of `cookie`. */
export async function book(cookie: string, patientId: string, specialistId: string, serviceId: string,
  daysAhead = 0) {
  const [slot] = await freeSlots(cookie, specialistId, serviceId, daysFromToday(daysAhead),
    daysFromToday(daysAhead + 4))
  if (!slot) throw new Error('No free time to book')
  const hold = await request<{ id: string }>(`${APPT_URL}/holds`, 'POST', cookie,
    { patientId, specialistId, serviceId, startAt: slot.start }, { 'Idempotency-Key': randomUUID() })
  await request(`${APPT_URL}/${hold.id}/confirm`, 'POST', cookie)
  return { id: hold.id, start: slot.start }
}

export interface Rules { checkInOpensMinutes: number }

export const readRules = (adminCookie: string) => request<Rules>(`${APPT_URL}/settings`, 'GET', adminCookie)

export const saveRules = (adminCookie: string, rules: Rules) =>
  request(`${APPT_URL}/settings`, 'PUT', adminCookie, rules)
