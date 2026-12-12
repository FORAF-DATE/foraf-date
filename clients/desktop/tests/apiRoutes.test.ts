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
    expect(isAllowedApiRequest({ service: 'medp', method: 'GET', path: 'specialists' })).toBe(false)
    expect(isAllowedApiRequest({ service: 'constructor', method: 'GET', path: 'services' })).toBe(false)
    expect(isAllowedApiRequest({ service: 'catalog', method: 'GET' })).toBe(false)
    expect(isAllowedApiRequest({ service: 'catalog', path: 'services' })).toBe(false)
    expect(isAllowedApiRequest(null)).toBe(false)
    expect(isAllowedApiRequest('services')).toBe(false)
    expect(isAllowedApiRequest(undefined)).toBe(false)
  })
})
