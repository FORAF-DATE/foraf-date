import type { ApiMethod, ApiRequest, ApiService } from '../shared/bridge'

const UUID = '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}'

interface Rule {
  method: ApiMethod
  pattern: RegExp
}

/** Paths are relative to the API base of each service (`/api/auth/` for MS-Auth, `/api/v1/` for the catalog, `/api/v1/medical-professionals/` for medp,
 * `/api/v1/appointments/` for appointments, `/api/v1/payments/` for payments, `/api/v1/records/` for records, `/api/v1/` for orders). */
const RULES: Record<ApiService, Rule[]> = {
  auth: [
    { method: 'POST', pattern: /^staff\/accounts\/list$/ },
    { method: 'POST', pattern: /^staff\/accounts\/[A-Za-z0-9._-]{1,64}\/(disable|enable)$/ },
  ],
  catalog: [
    { method: 'GET', pattern: /^services$/ },
    { method: 'PATCH', pattern: new RegExp(`^services/${UUID}/status$`) },
    { method: 'GET', pattern: new RegExp(`^services/${UUID}/specialists$`) },
    { method: 'GET', pattern: /^specialties$/ },
    { method: 'GET', pattern: /^catalog\/price$/ },
    { method: 'PUT', pattern: /^catalog\/price$/ },
  ],
  appointments: [
    { method: 'GET', pattern: /^patients\?term=[^&#]{1,200}$/ },
    { method: 'GET', pattern: new RegExp(`^specialists\\?serviceId=${UUID}$`) },
    { method: 'GET', pattern: new RegExp(`^availability\\?specialistId=${UUID}&serviceId=${UUID}&from=\\d{4}-\\d{2}-\\d{2}&to=\\d{4}-\\d{2}-\\d{2}(&patientId=${UUID})?(&appointmentId=${UUID})?$`) },
    { method: 'POST', pattern: /^holds$/ },
    { method: 'DELETE', pattern: new RegExp(`^holds/${UUID}$`) },
    { method: 'POST', pattern: new RegExp(`^${UUID}/(confirm|check-in|not-attended|left|start|complete|cancel)$`) },
    { method: 'PATCH', pattern: new RegExp(`^${UUID}/schedule$`) },
    { method: 'POST', pattern: /^check-in$/ },
    { method: 'POST', pattern: /^graphql$/ },
    { method: 'GET', pattern: /^settings$/ },
    { method: 'PUT', pattern: /^settings$/ },
    { method: 'GET', pattern: /^flagged$/ },
  ],
  payments: [
    { method: 'POST', pattern: /^counter$/ },
    { method: 'GET', pattern: /^refunds\/pending-authorization$/ },
    { method: 'GET', pattern: /^refunds\/lookup\?identification=\d{10}$/ },
    { method: 'POST', pattern: new RegExp(`^${UUID}/refunds/(authorization|delivery)$`) },
    { method: 'GET', pattern: /^movements(\/daily-closing)?\?date=\d{4}-\d{2}-\d{2}$/ },
  ],
  records: [
    { method: 'GET', pattern: new RegExp(`^patients/${UUID}/history$`) },
    { method: 'GET', pattern: new RegExp(`^consultations/by-appointment/${UUID}$`) },
    { method: 'PUT', pattern: new RegExp(`^consultations/by-appointment/${UUID}$`) },
    { method: 'POST', pattern: new RegExp(`^consultations/${UUID}/(sign|addenda)$`) },
  ],
  orders: [
    { method: 'GET', pattern: /^orders\/pending-review$/ },
    { method: 'GET', pattern: new RegExp(`^orders/patients/${UUID}$`) },
    { method: 'GET', pattern: new RegExp(`^orders/${UUID}(/files/${UUID})?$`) },
    { method: 'POST', pattern: /^orders$/ },
    { method: 'PATCH', pattern: new RegExp(`^orders/${UUID}/(review|return|cancel)$`) },
  ],
  medp: [
    { method: 'GET', pattern: /^clinic-hours$/ },
    { method: 'PUT', pattern: /^clinic-hours$/ },
    { method: 'GET', pattern: /^specialists$/ },
    { method: 'GET', pattern: new RegExp(`^specialty-services\\?specialtyIds=${UUID}(,${UUID})*$`) },
    { method: 'GET', pattern: /^specialists\/me$/ },
    { method: 'POST', pattern: /^specialists$/ },
    { method: 'PUT', pattern: new RegExp(`^specialists/${UUID}$`) },
    { method: 'PATCH', pattern: new RegExp(`^specialists/${UUID}/status$`) },
    { method: 'GET', pattern: new RegExp(`^specialists/${UUID}/schedules$`) },
    { method: 'PUT', pattern: new RegExp(`^specialists/${UUID}/schedules$`) },
    { method: 'GET', pattern: new RegExp(`^specialists/${UUID}/blocks$`) },
    { method: 'POST', pattern: new RegExp(`^specialists/${UUID}/blocks$`) },
    { method: 'DELETE', pattern: new RegExp(`^specialists/${UUID}/blocks/${UUID}$`) },
  ],
}

function isApiService(value: unknown): value is ApiService {
  return typeof value === 'string' && Object.hasOwn(RULES, value)
}

/** True only for an allow-listed call, so a compromised renderer cannot use the session for anything else. */
export function isAllowedApiRequest(request: unknown): request is ApiRequest {
  if (request === null || typeof request !== 'object') return false
  const { service, method, path, idempotencyKey } = request as Record<string, unknown>
  if (idempotencyKey !== undefined && !(typeof idempotencyKey === 'string' && /^[\w-]{1,80}$/.test(idempotencyKey))) return false
  if (!isApiService(service) || typeof method !== 'string' || typeof path !== 'string') return false
  return RULES[service].some((rule) => rule.method === method && rule.pattern.test(path))
}
