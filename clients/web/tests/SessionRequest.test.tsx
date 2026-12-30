import { afterEach, expect, it, vi } from 'vitest'
import { Capacitor, CapacitorHttp } from '@capacitor/core'
import { sessionRequest } from '../src/services/sessionRequest'

vi.mock('@capacitor/core', () => ({
  Capacitor: { isNativePlatform: vi.fn() },
  CapacitorHttp: { request: vi.fn() },
}))

afterEach(() => vi.unstubAllGlobals())

it('uses the native cookie transport with the two local Android API ports', async () => {
  vi.mocked(Capacitor.isNativePlatform).mockReturnValue(true)
  vi.mocked(CapacitorHttp.request)
    .mockResolvedValueOnce({
      status: 200,
      data: { username: 'ana' },
      url: 'http://10.0.2.2:8080/api/auth/patients/login',
      headers: { 'Set-Cookie': 'foraf_session=fixture; HttpOnly' },
    })
    .mockResolvedValueOnce({
      status: 404,
      data: { code: 'PROFILE_NOT_FOUND' },
      url: 'http://10.0.2.2:8081/api/patients/me',
      headers: {},
    })

  const login = await sessionRequest('/api/auth/patients/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'ana', password: 'test fixture password' }),
  })
  expect(login.headers.has('Set-Cookie')).toBe(false)
  expect(await login.json()).toEqual({ username: 'ana' })
  expect((await sessionRequest('/api/patients/me')).status).toBe(404)
  expect(CapacitorHttp.request).toHaveBeenNthCalledWith(1, expect.objectContaining({
    url: 'http://10.0.2.2:8080/api/auth/patients/login',
    headers: { 'content-type': 'application/json', 'x-session-request': '1' },
  }))
  expect(CapacitorHttp.request).toHaveBeenNthCalledWith(2, expect.objectContaining({
    url: 'http://10.0.2.2:8081/api/patients/me',
  }))
})

it('keeps the error code of a problem response that the native layer returns as text', async () => {
  vi.mocked(Capacitor.isNativePlatform).mockReturnValue(true)
  vi.mocked(CapacitorHttp.request).mockResolvedValueOnce({
    status: 409,
    data: '{"status":409,"code":"PATIENT_OVERLAP"}',
    url: 'http://10.0.2.2:8084/api/v1/appointments/holds',
    headers: { 'Content-Type': 'application/problem+json' },
  })

  const response = await sessionRequest('/api/v1/appointments/holds')

  expect(await response.json()).toEqual({ status: 409, code: 'PATIENT_OVERLAP' })
})

it('declares JSON on a native request that changes data and has no body', async () => {
  vi.mocked(Capacitor.isNativePlatform).mockReturnValue(true)
  vi.mocked(CapacitorHttp.request).mockResolvedValueOnce({ status: 200, data: {}, url: '', headers: {} })

  await sessionRequest('/api/v1/appointments/1/cancel', { method: 'POST' })

  expect(CapacitorHttp.request).toHaveBeenLastCalledWith(expect.objectContaining({
    headers: { 'content-type': 'application/json', 'x-session-request': '1' },
  }))
})

it('waits longer for a payment than for the other native requests', async () => {
  vi.mocked(Capacitor.isNativePlatform).mockReturnValue(true)
  vi.mocked(CapacitorHttp.request).mockClear()
  vi.mocked(CapacitorHttp.request).mockResolvedValue({ status: 200, data: {}, url: '', headers: {} })

  await sessionRequest('/api/v1/payments/intents', { method: 'POST' })
  await sessionRequest('/api/v1/appointments/me')

  expect(vi.mocked(CapacitorHttp.request).mock.calls.map(([options]) => options.readTimeout)).toEqual([30000, 10000])
})
