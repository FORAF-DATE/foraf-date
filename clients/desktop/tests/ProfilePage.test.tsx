import '@testing-library/jest-dom/vitest'
import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AppRouter from '../src/routes/AppRouter'

const fetchMock = vi.fn()

const RETINA = 'a0000000-0000-4000-8000-000000000001'
const GLAUCOMA = 'a0000000-0000-4000-8000-000000000002'
const OWN_ID = 'b0000000-0000-4000-8000-000000000009'

function apiResponse(status: number, body: unknown): Response {
  return { ok: status >= 200 && status < 300, status, json: async () => body } as Response
}

type Respond = (init: RequestInit | undefined) => Response | Promise<Response>
let routes: Array<{ method: string; suffix: string; respond: Respond }> = []
let calls: Array<{ method: string; url: string; body: unknown }> = []

function on(method: string, suffix: string, respond: Respond | Response) {
  routes.unshift({ method, suffix, respond: typeof respond === 'function' ? respond : () => respond })
}

const OWN = {
  id: OWN_ID, authUserId: 'auth-1', fullName: 'Mateo Silva', professionalLicenseNumber: 'MSP-OFT-0555',
  contactEmail: 'mateo@foraf.org', status: 'ACTIVE', specialties: [{ id: RETINA, name: 'Retina' }], services: [],
  createdAt: '2026-12-12T10:00:00Z', updatedAt: '2026-12-12T10:00:00Z',
}

function defaultApi(role = 'OPHTHALMOLOGIST') {
  on('GET', '/staff/me', apiResponse(200, { username: 'ophthalmologist.test', role }))
  on('GET', '/api/v1/specialties', apiResponse(200, [
    { id: RETINA, code: 'RET', name: 'Retina', description: null, active: true },
    { id: GLAUCOMA, code: 'GLA', name: 'Glaucoma', description: null, active: true },
  ]))
  on('GET', `/specialists/${OWN_ID}/schedules`, apiResponse(200, { specialistId: OWN_ID, schedules: [] }))
  on('GET', `/specialists/${OWN_ID}/blocks`, apiResponse(200, []))
  on('GET', '/specialty-services', apiResponse(200, []))
}

function specialistCalls(method?: string) {
  return calls.filter((call) => call.url.includes('/specialists') && (method === undefined || call.method === method))
}

async function openProfile() {
  render(
    <MemoryRouter initialEntries={['/perfil']}>
      <AppRouter />
    </MemoryRouter>,
  )
  return screen.findByRole('heading', { name: 'Perfil' })
}

describe('Perfil del oftalmólogo en Electron Desktop (MEDP-FE-01)', () => {
  beforeEach(() => {
    fetchMock.mockReset()
    routes = []
    calls = []
    fetchMock.mockImplementation(async (url: string, init?: RequestInit) => {
      const method = init?.method ?? 'GET'
      calls.push({ method, url, body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined })
      const route = routes.find((candidate) => candidate.method === method && (url.endsWith(candidate.suffix) || url.split('?')[0].endsWith(candidate.suffix)))
      if (!route) throw new Error(`Unexpected request: ${method} ${url}`)
      return route.respond(init)
    })
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it.each(['ADMINISTRATOR', 'RECEPTIONIST'])('bloquea el perfil al rol %s sin llamar a la API', async (role) => {
    defaultApi(role)
    await openProfile()

    expect(await screen.findByRole('alert')).toHaveTextContent('No tienes acceso a esta sección.')
    expect(specialistCalls()).toHaveLength(0)
  })

  it('muestra el perfil propio de solo lectura sin pedir el directorio', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
    await openProfile()

    expect(await screen.findByText('Mateo Silva', { selector: 'dd' })).toBeInTheDocument()
    expect(screen.getByText('MSP-OFT-0555')).toBeInTheDocument()
    expect(screen.getByText('Retina')).toBeInTheDocument()
    expect(screen.queryByLabelText('Nombre completo')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Guardar cambios' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Editar perfil' })).toBeInTheDocument()
    expect(specialistCalls().filter((call) => call.url.endsWith('/specialists'))).toHaveLength(0)
    expect(specialistCalls().some((call) => call.url.endsWith('/specialists/me'))).toBe(true)
  })

  it('registra el perfil la primera vez, cuando el servidor responde 404', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(404, { detail: 'No specialist profile' }))
    on('POST', '/api/v1/medical-professionals/specialists', (init) => apiResponse(201, { ...OWN, ...JSON.parse(String(init?.body)),
      specialties: [{ id: GLAUCOMA, name: 'Glaucoma' }] }))
    const user = userEvent.setup({ delay: null })
    await openProfile()

    await user.type(await screen.findByLabelText('Nombre completo'), '  Mateo Silva ')
    await user.type(screen.getByLabelText('Número de licencia profesional'), 'MSP-OFT-0555')
    await user.click(screen.getByRole('checkbox', { name: 'Glaucoma' }))
    await user.click(screen.getByRole('button', { name: 'Guardar perfil' }))

    expect(await screen.findByText('Perfil guardado correctamente.')).toBeInTheDocument()
    expect(specialistCalls('POST')[0].body).toEqual({
      fullName: 'Mateo Silva', professionalLicenseNumber: 'MSP-OFT-0555', contactEmail: null, specialtyIds: [GLAUCOMA], serviceIds: [],
    })
    expect(screen.queryByLabelText('Nombre completo')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Editar perfil' })).toBeInTheDocument()
    expect(screen.getByText('Mateo Silva', { selector: 'dd' })).toBeInTheDocument()
  })

  it('edita el perfil existente con PUT sobre su propio id', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
    on('PUT', `/api/v1/medical-professionals/specialists/${OWN_ID}`, (init) => apiResponse(200, { ...OWN, ...JSON.parse(String(init?.body)) }))
    const user = userEvent.setup({ delay: null })
    await openProfile()

    await user.click(await screen.findByRole('button', { name: 'Editar perfil' }))
    expect(screen.getByRole('checkbox', { name: 'Retina' })).toBeChecked()
    expect(screen.getByRole('checkbox', { name: 'Glaucoma' })).not.toBeChecked()
    const name = screen.getByLabelText('Nombre completo')
    await user.clear(name)
    await user.type(name, 'Mateo A. Silva')
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await screen.findByText('Perfil guardado correctamente.')).toBeInTheDocument()
    expect(specialistCalls('PUT')[0].body).toMatchObject({ fullName: 'Mateo A. Silva', contactEmail: 'mateo@foraf.org', specialtyIds: [RETINA] })
    expect(screen.queryByLabelText('Nombre completo')).not.toBeInTheDocument()
    expect(screen.getByText('Mateo A. Silva', { selector: 'dd' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Editar perfil' })).toBeInTheDocument()
  })

  it('cancela la edición y vuelve a mostrar lo guardado sin enviar nada', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
    const user = userEvent.setup({ delay: null })
    await openProfile()

    await user.click(await screen.findByRole('button', { name: 'Editar perfil' }))
    await user.type(screen.getByLabelText('Nombre completo'), ' extra')
    await user.click(screen.getByRole('button', { name: 'Cancelar' }))

    expect(screen.getByText('Mateo Silva', { selector: 'dd' })).toBeInTheDocument()
    expect(screen.queryByLabelText('Nombre completo')).not.toBeInTheDocument()
    expect(specialistCalls('PUT')).toHaveLength(0)
    await user.click(screen.getByRole('button', { name: 'Editar perfil' }))
    expect(screen.getByLabelText('Nombre completo')).toHaveValue('Mateo Silva')
  })

  it('valida los campos antes de enviar', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(404, { detail: 'none' }))
    const user = userEvent.setup({ delay: null })
    await openProfile()
    await screen.findByLabelText('Nombre completo')

    await user.click(screen.getByRole('button', { name: 'Guardar perfil' }))

    expect(screen.getByText('Ingresa tu nombre completo.')).toBeInTheDocument()
    expect(screen.getByText('Ingresa tu número de licencia profesional.')).toBeInTheDocument()
    expect(screen.getByText('Elige al menos una especialidad.')).toBeInTheDocument()
    expect(screen.getByLabelText('Nombre completo')).toHaveAttribute('aria-invalid', 'true')
    expect(specialistCalls('POST')).toHaveLength(0)
  })

  it('muestra la licencia duplicada junto a su campo y conserva lo escrito', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(404, { detail: 'none' }))
    on('POST', '/api/v1/medical-professionals/specialists', apiResponse(409, {
      detail: 'Professional license number MSP-1 already belongs to another specialist',
    }))
    const user = userEvent.setup({ delay: null })
    await openProfile()

    await user.type(await screen.findByLabelText('Nombre completo'), 'Mateo Silva')
    await user.type(screen.getByLabelText('Número de licencia profesional'), 'MSP-1')
    await user.click(screen.getByRole('checkbox', { name: 'Retina' }))
    await user.click(screen.getByRole('button', { name: 'Guardar perfil' }))

    expect(await screen.findByText('Ese número de licencia ya pertenece a otro especialista.')).toBeInTheDocument()
    expect(screen.getByLabelText('Número de licencia profesional')).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByLabelText('Nombre completo')).toHaveValue('Mateo Silva')
  })

  it('avisa que el perfil está desactivado y no deja editar datos, horario ni bloqueos', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, { ...OWN, status: 'INACTIVE' }))
    await openProfile()

    expect(await screen.findByText(/Tu perfil está desactivado/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Editar perfil' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Editar horario' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Nuevo bloqueo' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Liberar bloqueo/ })).not.toBeInTheDocument()
  })

  it('muestra el error de carga y permite reintentar', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(403, { detail: 'Forbidden' }))
    const user = userEvent.setup({ delay: null })
    await openProfile()

    expect(await screen.findByRole('alert')).toHaveTextContent('No tienes permiso para realizar esta acción.')
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByText('Mateo Silva', { selector: 'dd' })).toBeInTheDocument()
  })

  it('guarda los servicios que el especialista marca y en lectura muestra solo esos (MEDP-DEV-09)', async () => {
    const exam = { id: 'c0000000-0000-4000-8000-000000000001', code: 'RET-EXAM', name: 'Examen de retina', durationMinutes: 30 }
    const laser = { id: 'c0000000-0000-4000-8000-000000000002', code: 'RET-LASER', name: 'Láser de retina', durationMinutes: 45 }
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
    on('GET', '/specialty-services', apiResponse(200, [exam, laser]))
    on('PUT', `/specialists/${OWN_ID}`, apiResponse(200, { ...OWN, services: [{ id: exam.id, name: exam.name }] }))
    await openProfile()

    await userEvent.click(await screen.findByRole('button', { name: 'Editar perfil' }))
    expect(screen.getByText(/Si no marcas ninguno, atenderás todos los servicios/)).toBeInTheDocument()
    await userEvent.click(await screen.findByLabelText('Examen de retina'))
    await userEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await screen.findByText('Perfil guardado correctamente.')).toBeInTheDocument()
    expect(specialistCalls('PUT')[0].body).toMatchObject({ serviceIds: [exam.id] })
    expect(await screen.findByText('Examen de retina')).toBeInTheDocument()
    expect(screen.queryByText('Láser de retina')).not.toBeInTheDocument()
  })

  it('avisa que un servicio marcado ya no está disponible y vuelve a leer la lista (MEDP-DEV-09)', async () => {
    const exam = { id: 'c0000000-0000-4000-8000-000000000001', code: 'RET-EXAM', name: 'Examen de retina', durationMinutes: 30 }
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
    on('GET', '/specialty-services', apiResponse(200, [exam]))
    on('PUT', `/specialists/${OWN_ID}`, apiResponse(400, {
      status: 400, detail: 'Every selected service must be an active service of the selected specialties',
    }))
    await openProfile()

    await userEvent.click(await screen.findByRole('button', { name: 'Editar perfil' }))
    await userEvent.click(await screen.findByLabelText('Examen de retina'))
    on('GET', '/specialty-services', apiResponse(200, []))
    await userEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await screen.findByText(/no está disponible temporalmente/)).toBeInTheDocument()
    expect(await screen.findByText('No hay servicios disponibles para estas especialidades.')).toBeInTheDocument()
    expect(screen.queryByLabelText('Examen de retina')).not.toBeInTheDocument()
  })

  it('actualiza los servicios en vivo y avisa si se desactiva uno marcado (MEDP-DEV-09)', async () => {
    const exam = { id: 'c0000000-0000-4000-8000-000000000001', code: 'RET-EXAM', name: 'Examen de retina', durationMinutes: 30 }
    const listeners: Array<(message: { type: 'update' }) => void> = []
    window.staffStream = {
      open: (target, listener) => {
        if (target === 'price') listeners.push(listener)
        return () => {}
      },
    }
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
    on('GET', '/specialty-services', apiResponse(200, [exam]))
    try {
      await openProfile()
      await userEvent.click(await screen.findByRole('button', { name: 'Editar perfil' }))
      await userEvent.click(await screen.findByLabelText('Examen de retina'))

      on('GET', '/specialty-services', apiResponse(200, []))
      act(() => listeners.forEach((listener) => listener({ type: 'update' })))

      expect(await screen.findByText('Un servicio que marcaste no está disponible temporalmente.')).toBeInTheDocument()
      expect(screen.queryByLabelText('Examen de retina')).not.toBeInTheDocument()
    } finally {
      delete window.staffStream
    }
  })

  it('muestra los servicios de las especialidades marcadas y los quita al desmarcar (SRVC-DEV-06)', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(404, { status: 404 }))
    on('GET', '/specialty-services', apiResponse(200, [
      { id: 'c0000000-0000-4000-8000-000000000001', code: 'RET-EXAM', name: 'Examen de retina', durationMinutes: 30 },
    ]))
    await openProfile()
    expect(await screen.findByText('Marca una especialidad para ver sus servicios.')).toBeInTheDocument()

    await userEvent.click(screen.getByLabelText('Retina'))
    expect(await screen.findByText('Examen de retina')).toBeInTheDocument()
    expect(calls.some((call) => call.url.endsWith(`/specialty-services?specialtyIds=${RETINA}`))).toBe(true)

    await userEvent.click(screen.getByLabelText('Retina'))
    expect(screen.queryByText('Examen de retina')).not.toBeInTheDocument()
    expect(screen.getByText('Marca una especialidad para ver sus servicios.')).toBeInTheDocument()
  })

  it('permite guardar el perfil aunque el catálogo no responda (SRVC-DEV-06)', async () => {
    defaultApi()
    on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
    on('GET', '/specialty-services', apiResponse(503, { status: 503 }))
    on('PUT', `/specialists/${OWN_ID}`, apiResponse(200, OWN))
    await openProfile()

    expect(await screen.findByText(/No se pudieron cargar los servicios/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Editar perfil' }))
    await userEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText('Perfil guardado correctamente.')).toBeInTheDocument()
  })
})
