import { describe, expect, it } from 'vitest'
import { isAllowedApiRequest } from '../electron/apiRoutes'

const ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02'

describe('Llamadas permitidas al proceso principal (SRVC-FE-01)', () => {
  it.each([
    ['GET', 'services'],
    ['GET', 'catalog/price'],
    ['PUT', 'catalog/price'],
    ['PATCH', `services/${ID}/status`],
    ['GET', `services/${ID}/specialists`],
    ['GET', 'specialties'],
  ])('permite %s %s del catálogo', (method, path) => {
    expect(isAllowedApiRequest({ service: 'catalog', method, path })).toBe(true)
  })

  it.each([
    ['POST', 'staff/accounts/list'],
    ['POST', 'staff/accounts/oftalmologia1.foraf/disable'],
    ['POST', 'staff/accounts/recepcion.foraf/enable'],
  ])('permite %s %s de MS-Auth', (method, path) => {
    expect(isAllowedApiRequest({ service: 'auth', method, path })).toBe(true)
  })

  it.each([
    ['GET', 'staff/accounts/list'],
    ['POST', 'staff/accounts/list/extra'],
    ['POST', 'staff/accounts/oftalmologia1.foraf/delete'],
    ['POST', 'staff/accounts/../me/disable'],
    ['POST', 'staff/accounts//disable'],
    ['POST', 'staff/login'],
    ['DELETE', 'staff/accounts/oftalmologia1.foraf/disable'],
  ])('rechaza %s %s de MS-Auth', (method, path) => {
    expect(isAllowedApiRequest({ service: 'auth', method, path })).toBe(false)
  })

  it.each([
    ['GET', 'specialists'],
    ['GET', 'specialists/me'],
    ['GET', 'specialty-services?specialtyIds=a0000000-0000-4000-8000-000000000001,a0000000-0000-4000-8000-000000000002'],
    ['POST', 'specialists'],
    ['PUT', `specialists/${ID}`],
    ['PATCH', `specialists/${ID}/status`],
    ['GET', 'clinic-hours'],
    ['PUT', 'clinic-hours'],
    ['GET', `specialists/${ID}/schedules`],
    ['PUT', `specialists/${ID}/schedules`],
    ['GET', `specialists/${ID}/blocks`],
    ['POST', `specialists/${ID}/blocks`],
    ['DELETE', `specialists/${ID}/blocks/${ID}`],
  ])('permite %s %s de especialistas', (method, path) => {
    expect(isAllowedApiRequest({ service: 'medp', method, path })).toBe(true)
  })

  it.each([
    ['DELETE', `specialists/${ID}`],
    ['GET', `specialists/${ID}`],
    ['PUT', 'specialists'],
    ['POST', `specialists/${ID}`],
    ['PATCH', 'specialists/me'],
    ['GET', 'specialty-services'],
    ['GET', 'specialty-services?specialtyIds=all'],
    ['POST', `specialists/${ID}/schedules`],
    ['DELETE', `specialists/${ID}/blocks`],
    ['PATCH', `specialists/${ID}/blocks/${ID}`],
    ['GET', `specialists/${ID}/blocks/${ID}`],
    ['GET', `specialists/${ID}/blocks?status=ACTIVE`],
    ['GET', 'specialists/availability-stream'],
    ['GET', 'specialists?status=ACTIVE'],
    ['GET', 'services'],
  ])('rechaza %s %s de especialistas', (method, path) => {
    expect(isAllowedApiRequest({ service: 'medp', method, path })).toBe(false)
  })

  it('no mezcla las rutas de un servicio con las del otro', () => {
    expect(isAllowedApiRequest({ service: 'catalog', method: 'GET', path: 'specialists' })).toBe(false)
  })

  it.each([
    ['DELETE', `services/${ID}`],
    ['PUT', 'services'],
    ['POST', 'services'],
    ['POST', `services/${ID}`],
    ['GET', `services/${ID}/status`],
    ['PATCH', `services/${ID}`],
    ['PUT', `services/${ID}`],
    ['POST', 'catalog/price'],
    ['DELETE', 'catalog/price'],
    ['GET', 'catalog/price/history'],
    ['GET', 'catalog'],
    ['GET', 'services/no-es-un-uuid/specialists'],
    ['GET', `services/${ID}/specialists/extra`],
    ['GET', '../auth/staff/me'],
    ['GET', 'services?active=true'],
    ['GET', '/services'],
    ['GET', `services/${ID}/../${ID}`],
  ])('rechaza %s %s', (method, path) => {
    expect(isAllowedApiRequest({ service: 'catalog', method, path })).toBe(false)
  })

  it('rechaza servicios desconocidos y peticiones mal formadas', () => {
    expect(isAllowedApiRequest({ service: 'schedules', method: 'GET', path: 'specialists' })).toBe(false)
    expect(isAllowedApiRequest({ service: 'constructor', method: 'GET', path: 'services' })).toBe(false)
    expect(isAllowedApiRequest({ service: 'catalog', method: 'GET' })).toBe(false)
    expect(isAllowedApiRequest({ service: 'catalog', path: 'services' })).toBe(false)
    expect(isAllowedApiRequest(null)).toBe(false)
    expect(isAllowedApiRequest('services')).toBe(false)
    expect(isAllowedApiRequest(undefined)).toBe(false)
  })
})
