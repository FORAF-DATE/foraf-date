import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiProblemError } from '../src/services/apiClient'
import {
  changeServiceStatus,
  createService,
  listCompatibleSpecialists,
  listServices,
  listSpecialties,
  updateService,
} from '../src/services/catalogApi'
import { ApiConnectionError } from '../src/services/staffApi'
import type { ServiceInput } from '../src/types/catalog'

const fetchMock = vi.fn()
const ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02'

function apiResponse(status: number, body: unknown): Response {
  return { ok: status >= 200 && status < 300, status, json: async () => body } as Response
}

const input: ServiceInput = {
  specialtyId: ID,
  compatibleSpecialtyIds: [],
  code: 'OCT',
  name: 'Tomografía',
  description: null,
  durationMinutes: 30,
  price: 45,
  requiresPreparation: false,
}

describe('Cliente de la API del catálogo (SRVC-FE-01)', () => {
  beforeEach(() => {
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    delete window.staffApi
  })

  describe('sin el puente de Electron (navegador)', () => {
    it('lee los servicios con la cookie de sesión y sin cabecera de mutación', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(200, [{ id: ID }]))

      const result = await listServices()

      expect(result).toEqual([{ id: ID }])
      const [url, init] = fetchMock.mock.calls[0]
      expect(url).toBe('/api/v1/services')
      expect(init).toMatchObject({ method: 'GET', credentials: 'include' })
      expect(init.headers).toEqual({ Accept: 'application/json' })
      expect(init.body).toBeUndefined()
    })

    it('lee las especialidades y los especialistas compatibles', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(200, []))
      fetchMock.mockResolvedValueOnce(apiResponse(200, [{ id: 's1', fullName: 'Valeria Mendoza', specialtyIds: [] }]))

      await listSpecialties()
      const specialists = await listCompatibleSpecialists(ID)

      expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/specialties')
      expect(fetchMock.mock.calls[1][0]).toBe(`/api/v1/services/${ID}/specialists`)
      expect(specialists[0].fullName).toBe('Valeria Mendoza')
    })

    it('crea un servicio con cuerpo JSON y la cabecera de sesión', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(201, { id: ID }))

      await createService(input)

      const [url, init] = fetchMock.mock.calls[0]
      expect(url).toBe('/api/v1/services')
      expect(init.method).toBe('POST')
      expect(init.headers).toEqual({
        Accept: 'application/json',
        'X-Session-Request': '1',
        'Content-Type': 'application/json',
      })
      expect(JSON.parse(init.body)).toEqual(input)
    })

    it('reemplaza un servicio con PUT y cambia su estado con PATCH', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(200, { id: ID }))
      fetchMock.mockResolvedValueOnce(apiResponse(200, { id: ID }))

      await updateService(ID, input)
      await changeServiceStatus(ID, false)

      expect(fetchMock.mock.calls[0][0]).toBe(`/api/v1/services/${ID}`)
      expect(fetchMock.mock.calls[0][1].method).toBe('PUT')
      expect(fetchMock.mock.calls[1][0]).toBe(`/api/v1/services/${ID}/status`)
      expect(fetchMock.mock.calls[1][1].method).toBe('PATCH')
      expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({ active: false })
    })

    it('convierte un ProblemDetail en un error con estado y detalle', async () => {
      fetchMock.mockResolvedValueOnce(apiResponse(409, { status: 409, detail: "A service with code 'OCT' already exists" }))

      const error = await createService(input).catch((failure: unknown) => failure)

      expect(error).toBeInstanceOf(ApiProblemError)
      expect(error).toMatchObject({ status: 409, detail: "A service with code 'OCT' already exists" })
    })

    it('conserva el estado cuando el cuerpo del error no es JSON', async () => {
      fetchMock.mockResolvedValueOnce({ ok: false, status: 502, json: async () => { throw new Error('html') } } as unknown as Response)

      const error = await listServices().catch((failure: unknown) => failure)

      expect(error).toMatchObject({ status: 502, detail: undefined })
    })

    it('trata una respuesta correcta sin JSON como error', async () => {
      fetchMock.mockResolvedValueOnce({ ok: true, status: 200, json: async () => { throw new Error('vacío') } } as unknown as Response)

      await expect(listServices()).rejects.toBeInstanceOf(ApiProblemError)
    })

    it('reporta un fallo de red como error de conexión', async () => {
      fetchMock.mockRejectedValueOnce(new TypeError('Failed to fetch'))

      await expect(listServices()).rejects.toBeInstanceOf(ApiConnectionError)
    })
  })

  describe('con el puente de Electron', () => {
    it('envía la llamada por IPC y no usa fetch', async () => {
      const request = vi.fn().mockResolvedValue({ status: 200, body: JSON.stringify([{ id: ID }]) })
      window.staffApi = { request }

      const result = await listServices()

      expect(result).toEqual([{ id: ID }])
      expect(request).toHaveBeenCalledWith({ service: 'catalog', method: 'GET', path: 'services' })
      expect(fetchMock).not.toHaveBeenCalled()
    })

    it('envía el cuerpo de una mutación sin serializarlo en el renderer', async () => {
      const request = vi.fn().mockResolvedValue({ status: 201, body: JSON.stringify({ id: ID }) })
      window.staffApi = { request }

      await createService(input)

      expect(request).toHaveBeenCalledWith({ service: 'catalog', method: 'POST', path: 'services', body: input })
    })

    it('convierte la respuesta de error del proceso principal en un ProblemDetail', async () => {
      window.staffApi = { request: vi.fn().mockResolvedValue({ status: 403, body: JSON.stringify({ detail: 'Forbidden' }) }) }

      await expect(changeServiceStatus(ID, true)).rejects.toMatchObject({ status: 403 })
    })

    it('reporta un rechazo del puente como error de conexión', async () => {
      window.staffApi = { request: vi.fn().mockRejectedValue(new Error('timeout')) }

      await expect(listServices()).rejects.toBeInstanceOf(ApiConnectionError)
    })
  })
})
