import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  ApiConnectionError,
  ApiRequestError,
  getApiBaseUrl,
  getCurrentStaff,
  signInStaff,
  signOut,
} from '../src/services/staffApi'

const fetchMock = vi.fn()

function apiResponse(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
  } as Response
}

describe('API y Manejo de Sesión de Personal', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('fetch', fetchMock)
    sessionStorage.clear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('Resolución de URL Base de la API', () => {
    it('retorna la URL por defecto en entorno de desarrollo', () => {
      const url = getApiBaseUrl()
      expect(url).toBeDefined()
      expect(typeof url).toBe('string')
    })
  })

  describe('signInStaff', () => {
    it('retorna los datos del funcionario en status 200', async () => {
      fetchMock.mockResolvedValueOnce(
        apiResponse(200, {

          name: 'Ana Ruiz',
          username: 'admin.test',
          role: 'ADMINISTRATOR',
        }),
      )

      const result = await signInStaff({
        username: 'admin.test',
        password: 'Password123!',
      })

      expect(result).toEqual({

        name: 'Ana Ruiz',
        username: 'admin.test',
        role: 'ADMINISTRATOR',
      })
    })

    it('lanza ApiRequestError con código al recibir error del servidor', async () => {
      fetchMock.mockResolvedValueOnce(
        apiResponse(422, {
          code: 'INVALID_CREDENTIALS',
        }),
      )

      await expect(
        signInStaff({ username: 'bad.user', password: 'bad' }),
      ).rejects.toThrow(ApiRequestError)
    })

    it('lanza ApiConnectionError cuando fetch falla por red', async () => {
      fetchMock.mockRejectedValueOnce(new Error('Network error'))

      await expect(
        signInStaff({ username: 'user', password: 'password' }),
      ).rejects.toThrow(ApiConnectionError)
    })
  })

  describe('signOut', () => {
    it('llama a /logout con credenciales y CSRF y no lanza error en 204', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(204, null))

      await expect(signOut()).resolves.toBeUndefined()
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining('/logout'),
        expect.objectContaining({
          method: 'POST',
          credentials: 'include',
          headers: { 'X-Session-Request': '1' },
        }),
      )
    })

    it('lanza ApiRequestError cuando el servidor rechaza el logout', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(503, { code: 'SERVER_ERROR' }))

      await expect(signOut()).rejects.toThrow(ApiRequestError)
    })
  })

  it('recupera la identidad con el transporte de Electron', async () => {
    const identity = { name: 'Mateo Silva', username: 'ophthalmologist.test', role: 'OPHTHALMOLOGIST' }
    const request = vi.fn().mockResolvedValue({ status: 200, body: JSON.stringify(identity) })
    vi.stubGlobal('staffSession', { request })
    await expect(getCurrentStaff()).resolves.toEqual(identity)
    expect(request).toHaveBeenCalledWith('me', undefined)
    expect(fetchMock).not.toHaveBeenCalled()
  })
})
