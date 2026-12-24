import '@testing-library/jest-dom/vitest'
import { act, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AppRouter from '../src/routes/AppRouter'

const fetchMock = vi.fn()

const RETINA = 'a0000000-0000-4000-8000-000000000001'
const GLAUCOMA = 'a0000000-0000-4000-8000-000000000002'
const VALERIA = 'b0000000-0000-4000-8000-000000000001'
const ANDRES = 'b0000000-0000-4000-8000-000000000002'

function apiResponse(status: number, body: unknown): Response {
  return { ok: status >= 200 && status < 300, status, json: async () => body } as Response
}

type Respond = (init: RequestInit | undefined) => Response | Promise<Response>
let routes: Array<{ method: string; suffix: string; respond: Respond }> = []
let calls: Array<{ method: string; url: string; body: unknown }> = []

function on(method: string, suffix: string, respond: Respond | Response) {
  routes.unshift({ method, suffix, respond: typeof respond === 'function' ? respond : () => respond })
}

function specialist(id: string, fullName: string, license: string, status: 'ACTIVE' | 'INACTIVE', specialtyId: string, specialtyName: string) {
  return {
    id, authUserId: `auth-${id}`, fullName, professionalLicenseNumber: license, contactEmail: null, status,
    specialties: [{ id: specialtyId, name: specialtyName }], services: [] as Array<{ id: string; name: string | null }>, createdAt: '2026-12-12T10:00:00Z', updatedAt: '2026-12-12T10:00:00Z',
  }
}

const SPECIALISTS = [
  specialist(VALERIA, 'Valeria Mendoza', 'MSP-OFT-0891', 'ACTIVE', RETINA, 'Retina'),
  specialist(ANDRES, 'Andrés Núñez', 'MSP-OFT-0100', 'INACTIVE', GLAUCOMA, 'Glaucoma'),
]

function defaultApi(role = 'ADMINISTRATOR') {
  on('GET', '/staff/me', apiResponse(200, { username: 'ana', role }))
  on('GET', '/api/v1/medical-professionals/specialists', apiResponse(200, SPECIALISTS))
  on('GET', '/api/v1/specialties', apiResponse(200, [
    { id: RETINA, code: 'RET', name: 'Retina', description: null, active: true },
    { id: GLAUCOMA, code: 'GLA', name: 'Glaucoma', description: null, active: true },
  ]))
}

async function openDirectory() {
  render(
    <MemoryRouter initialEntries={['/especialistas']}>
      <AppRouter />
    </MemoryRouter>,
  )
  return screen.findByRole('heading', { name: 'Especialistas' })
}

describe('Directorio de especialistas en Electron Desktop (MEDP-FE-01)', () => {
  beforeEach(() => {
    fetchMock.mockReset()
    routes = []
    calls = []
    fetchMock.mockImplementation(async (url: string, init?: RequestInit) => {
      const method = init?.method ?? 'GET'
      calls.push({ method, url, body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined })
      const route = routes.find((candidate) => candidate.method === method && url.endsWith(candidate.suffix))
      if (!route) throw new Error(`Unexpected request: ${method} ${url}`)
      return route.respond(init)
    })
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('muestra a todos los especialistas con su estado al administrador', async () => {
    defaultApi()
    await openDirectory()

    const table = await screen.findByRole('table', { name: 'Especialistas' })
    expect(within(table).getByText('Valeria Mendoza')).toBeInTheDocument()
    expect(within(table).getByText('Andrés Núñez')).toBeInTheDocument()
    expect(within(table).getByText('Activo')).toBeInTheDocument()
    expect(within(table).getByText('Inactivo')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Nuevo|Crear|Editar/ })).not.toBeInTheDocument()
  })

  it.each(['RECEPTIONIST', 'OPHTHALMOLOGIST'])('bloquea el directorio al rol %s sin llamar a la API', async (role) => {
    defaultApi(role)
    await openDirectory()

    expect(await screen.findByRole('alert')).toHaveTextContent('No tienes acceso a esta sección.')
    expect(calls.filter((call) => call.url.includes('/specialists'))).toHaveLength(0)
  })

  it('muestra en la columna Servicios los elegidos, o Todos cuando no eligió ninguno (MEDP-DEV-09)', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists', apiResponse(200, [
      { ...SPECIALISTS[0], services: [{ id: 's-1', name: 'Examen de retina' }] },
      SPECIALISTS[1],
    ]))
    await openDirectory()

    expect(await screen.findByRole('cell', { name: 'Examen de retina' })).toBeInTheDocument()
    expect(screen.getByRole('cell', { name: 'Todos' })).toBeInTheDocument()
  })

  it('filtra por nombre, especialidad y estado y permite limpiar los filtros', async () => {
    defaultApi()
    const user = userEvent.setup({ delay: null })
    await openDirectory()
    await screen.findByRole('table', { name: 'Especialistas' })

    await user.type(screen.getByLabelText('Buscar'), 'andres')
    expect(screen.queryByText('Valeria Mendoza')).not.toBeInTheDocument()
    expect(screen.getByText('Andrés Núñez')).toBeInTheDocument()

    await user.clear(screen.getByLabelText('Buscar'))
    await user.selectOptions(screen.getByLabelText('Estado'), 'ACTIVE')
    expect(screen.queryByText('Andrés Núñez')).not.toBeInTheDocument()

    await user.selectOptions(screen.getByLabelText('Especialidad'), GLAUCOMA)
    expect(await screen.findByText('Ningún resultado coincide con los filtros.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Limpiar filtros' }))
    expect(screen.getByText('Valeria Mendoza')).toBeInTheDocument()
    expect(screen.getByText('Andrés Núñez')).toBeInTheDocument()
  })

  it('muestra el estado vacío cuando nadie se registró', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists', apiResponse(200, []))
    await openDirectory()

    expect(await screen.findByText('No hay información para mostrar.')).toBeInTheDocument()
  })

  it('desactiva un especialista después de confirmar y refleja el cambio', async () => {
    defaultApi()
    on('PATCH', `/specialists/${VALERIA}/status`, (init) => apiResponse(200, {
      ...SPECIALISTS[0], status: JSON.parse(String(init?.body)).status,
    }))
    const user = userEvent.setup({ delay: null })
    await openDirectory()
    await screen.findByRole('table', { name: 'Especialistas' })

    await user.click(screen.getByRole('button', { name: 'Desactivar Valeria Mendoza' }))
    const dialog = await screen.findByRole('dialog')
    expect(dialog).toHaveTextContent('Valeria Mendoza: dejará de aparecer al agendar')
    await user.click(within(dialog).getByRole('button', { name: 'Desactivar' }))

    expect(await screen.findByText('Desactivado correctamente.')).toBeInTheDocument()
    expect(calls.find((call) => call.method === 'PATCH')?.body).toEqual({ status: 'INACTIVE' })
    expect(screen.getByRole('button', { name: 'Activar Valeria Mendoza' })).toBeInTheDocument()
  })

  it('activa un especialista inactivo', async () => {
    defaultApi()
    on('PATCH', `/specialists/${ANDRES}/status`, apiResponse(200, { ...SPECIALISTS[1], status: 'ACTIVE' }))
    const user = userEvent.setup({ delay: null })
    await openDirectory()
    await screen.findByRole('table', { name: 'Especialistas' })

    await user.click(screen.getByRole('button', { name: 'Activar Andrés Núñez' }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Activar' }))

    expect(await screen.findByText('Activado correctamente.')).toBeInTheDocument()
    expect(calls.find((call) => call.method === 'PATCH')?.body).toEqual({ status: 'ACTIVE' })
  })

  it('muestra el error dentro del diálogo y no cambia el estado si el servidor rechaza', async () => {
    defaultApi()
    on('PATCH', `/specialists/${VALERIA}/status`, apiResponse(404, { detail: 'Specialist not found' }))
    const user = userEvent.setup({ delay: null })
    await openDirectory()
    await screen.findByRole('table', { name: 'Especialistas' })

    await user.click(screen.getByRole('button', { name: 'Desactivar Valeria Mendoza' }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Desactivar' }))

    expect(await within(screen.getByRole('dialog')).findByRole('alert'))
      .toHaveTextContent('No encontramos la información. Actualiza la lista e inténtalo de nuevo.')
    expect(screen.getByRole('button', { name: 'Desactivar Valeria Mendoza' })).toBeInTheDocument()
  })

  it('actualiza la lista en vivo sin perder la búsqueda', async () => {
    let notify: (message: { type: 'update' }) => void = () => {}
    // The layout also follows the session; this test only drives the agenda stream.
    const open = vi.fn((id: string | null, listener: typeof notify) => { if (id !== 'session') notify = listener; return () => {} })
    window.staffStream = { open }
    defaultApi()
    await openDirectory()
    await userEvent.type(await screen.findByLabelText('Buscar'), 'Lucía')
    on('GET', '/api/v1/medical-professionals/specialists', apiResponse(200, [
      ...SPECIALISTS,
      specialist('b0000000-0000-4000-8000-000000000003', 'Lucía Paredes', 'MSP-OFT-0777', 'ACTIVE', RETINA, 'Retina'),
    ]))

    act(() => notify({ type: 'update' }))

    expect(await screen.findByText('Lucía Paredes')).toBeInTheDocument()
    expect(screen.getByLabelText('Buscar')).toHaveValue('Lucía')
    expect(open).toHaveBeenCalledWith(null, expect.any(Function))
    delete window.staffStream
  })

  it('muestra el error de carga y permite reintentar', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists', apiResponse(503, { detail: 'down' }))
    const user = userEvent.setup({ delay: null })
    await openDirectory()

    expect(await screen.findByRole('alert')).toHaveTextContent('El directorio de especialistas no está disponible')
    on('GET', '/api/v1/medical-professionals/specialists', apiResponse(200, SPECIALISTS))
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('table', { name: 'Especialistas' })).toBeInTheDocument()
  })
})
