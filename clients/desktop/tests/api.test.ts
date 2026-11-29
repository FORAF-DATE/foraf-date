import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  ApiConnectionError,
  ApiRequestError,
  getApiBaseUrl,
  signInStaff,
  signOut,
} from '../src/services/staffApi'
import {
  clearStaffSession,
  getStaffSession,
  setStaffSession,
  STAFF_SESSION_KEY,
} from '../src/services/session'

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
          token: 'test-token',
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
        token: 'test-token',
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
    it('llama a /logout con el header Authorization y no lanza error en 204', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(204, null))

      await expect(signOut('my-token')).resolves.toBeUndefined()
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining('/logout'),
        expect.objectContaining({
          method: 'POST',
          headers: { Authorization: 'Bearer my-token' },
        }),
      )
    })

    it('lanza ApiRequestError cuando el servidor rechaza el logout', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(401, { code: 'SESSION_INVALID' }))

      await expect(signOut('invalid-token')).rejects.toThrow(ApiRequestError)
    })
  })

  describe('Gestión de sesión local', () => {
    it('almacena, recupera y limpia la sesión de funcionario', () => {
      expect(getStaffSession()).toBeNull()

      const staffData = {
        token: 'tok-1',
        name: 'Mateo Silva',
        username: 'ophthalmologist.test',
        role: 'OPHTHALMOLOGIST',
      }

      setStaffSession(staffData)
      expect(getStaffSession()).toEqual(staffData)

      clearStaffSession()
      expect(getStaffSession()).toBeNull()
      expect(sessionStorage.getItem(STAFF_SESSION_KEY)).toBeNull()
    })
  })
})
