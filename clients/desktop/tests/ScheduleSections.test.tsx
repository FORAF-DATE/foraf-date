import '@testing-library/jest-dom/vitest'
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AppRouter from '../src/routes/AppRouter'

const fetchMock = vi.fn()

const RETINA = 'a0000000-0000-4000-8000-000000000001'
const OWN_ID = 'b0000000-0000-4000-8000-000000000009'
const BLOCK_ID = 'c0000000-0000-4000-8000-000000000001'
const RELEASED_ID = 'c0000000-0000-4000-8000-000000000002'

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
  contactEmail: null, status: 'ACTIVE', specialties: [{ id: RETINA, name: 'Retina' }], services: [],
  createdAt: '2026-12-12T10:00:00Z', updatedAt: '2026-12-12T10:00:00Z',
}

function block(id: string, status: 'ACTIVE' | 'RELEASED', type: string, startAt: string, endAt: string, reason: string | null) {
  return {
    id, specialistId: OWN_ID, blockType: type, startAt, endAt, reason, status, createdBy: 'auth-1',
    releasedAt: status === 'RELEASED' ? '2026-12-13T10:00:00Z' : null, createdAt: '2026-12-12T10:00:00Z', updatedAt: '2026-12-12T10:00:00Z',
  }
}

const BLOCKS = [
  block(BLOCK_ID, 'ACTIVE', 'SURGERY', '2026-12-20T13:00:00Z', '2026-12-20T17:00:00Z', 'Cirugía de catarata'),
  block(RELEASED_ID, 'RELEASED', 'TRAINING', '2026-12-22T13:00:00Z', '2026-12-22T15:00:00Z', null),
]

const SLOTS = [
  { id: 's1', dayOfWeek: 1, startTime: '08:00:00', endTime: '12:00:00' },
  { id: 's2', dayOfWeek: 1, startTime: '14:00:00', endTime: '18:00:00' },
  { id: 's3', dayOfWeek: 3, startTime: '09:00:00', endTime: '13:00:00' },
]

function defaultApi(slots = SLOTS, blocks = BLOCKS) {
  on('GET', '/staff/me', apiResponse(200, { username: 'ophthalmologist.test', role: 'OPHTHALMOLOGIST' }))
  on('GET', '/api/v1/specialties', apiResponse(200, [{ id: RETINA, code: 'RET', name: 'Retina', description: null, active: true }]))
  on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
  on('GET', `/specialists/${OWN_ID}/schedules`, apiResponse(200, { specialistId: OWN_ID, schedules: slots }))
  on('GET', `/specialists/${OWN_ID}/blocks`, apiResponse(200, blocks))
  on('GET', `/specialty-services?specialtyIds=${RETINA}`, apiResponse(200, []))
}

function calls_(method: string, suffix: string) {
  return calls.filter((call) => call.method === method && call.url.endsWith(suffix))
}

async function openProfile() {
  render(
    <MemoryRouter initialEntries={['/perfil']}>
      <AppRouter />
    </MemoryRouter>,
  )
  return screen.findByRole('heading', { name: 'Horario semanal' })
}

describe('Horario semanal y bloqueos del oftalmólogo en Electron Desktop (MEDP-FE-01)', () => {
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

  describe('actualización en vivo', () => {
    let notify: ((message: { type: 'update' }) => void) | undefined
    const close = vi.fn()

    beforeEach(() => {
      close.mockReset()
      notify = undefined
      // The profile also follows the catalog stream; these tests drive the specialist's one.
      window.staffStream = { open: (id, listener) => { if (id !== 'price' && id !== 'session') notify = listener; return close } }
    })

    afterEach(() => {
      delete window.staffStream
    })

    /** Opens the profile and waits until it listens to the agenda, which happens right after it appears. */
    async function openLiveProfile() {
      await openProfile()
      await waitFor(() => expect(notify).toBeDefined())
    }

    it('recarga horario y bloqueos cuando cambian en otro equipo', async () => {
      defaultApi([], [])
      await openLiveProfile()
      await screen.findByText('Aún no has definido tu horario.')
      defaultApi()

      act(() => notify?.({ type: 'update' }))

      expect(await screen.findByText('08:00 – 12:00, 14:00 – 18:00')).toBeInTheDocument()
      expect(await screen.findByText('Cirugía de catarata')).toBeInTheDocument()
    })

    it('muestra y quita el aviso de perfil desactivado cuando el administrador cambia el estado', async () => {
      defaultApi()
      await openLiveProfile()
      expect(screen.queryByText(/Tu perfil está desactivado/)).not.toBeInTheDocument()

      on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, { ...OWN, status: 'INACTIVE' }))
      act(() => notify?.({ type: 'update' }))
      expect(await screen.findByText(/Tu perfil está desactivado/)).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Editar horario' })).not.toBeInTheDocument()

      on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, OWN))
      act(() => notify?.({ type: 'update' }))
      await waitFor(() => expect(screen.queryByText(/Tu perfil está desactivado/)).not.toBeInTheDocument())
      expect(await screen.findByRole('button', { name: 'Editar horario' })).toBeInTheDocument()
    })

    it('cierra el editor de horario abierto cuando el perfil se desactiva', async () => {
      defaultApi()
      await openLiveProfile()
      await userEvent.click(await screen.findByRole('button', { name: 'Editar horario' }))
      expect(await screen.findByRole('button', { name: 'Guardar horario' })).toBeInTheDocument()

      on('GET', '/api/v1/medical-professionals/specialists/me', apiResponse(200, { ...OWN, status: 'INACTIVE' }))
      act(() => notify?.({ type: 'update' }))

      await waitFor(() => expect(screen.queryByRole('button', { name: 'Guardar horario' })).not.toBeInTheDocument())
    })

    it('no pisa lo que se está editando y avisa del cambio', async () => {
      defaultApi()
      await openLiveProfile()
      await userEvent.click(await screen.findByRole('button', { name: 'Editar horario' }))
      defaultApi([])

      act(() => notify?.({ type: 'update' }))

      expect(await screen.findByText(/El horario cambió en otro equipo/)).toBeInTheDocument()
      expect(screen.getByLabelText('Lunes: hora de inicio 1')).toHaveValue('08:00')
    })
  })

  describe('horario semanal', () => {
    it('muestra el horario por día y los días sin atención', async () => {
      defaultApi()
      await openProfile()

      expect(await screen.findByText('08:00 – 12:00, 14:00 – 18:00')).toBeInTheDocument()
      expect(screen.getByText('09:00 – 13:00')).toBeInTheDocument()
      expect(screen.getAllByText('Sin atención')).toHaveLength(5)
      expect(screen.queryByLabelText(/hora de inicio/)).not.toBeInTheDocument()
    })

    it('avisa cuando todavía no hay horario', async () => {
      defaultApi([])
      await openProfile()

      expect(await screen.findByText('Aún no has definido tu horario.')).toBeInTheDocument()
    })

    it('edita el horario, lo guarda completo y vuelve a la vista de solo lectura', async () => {
      defaultApi()
      on('PUT', `/specialists/${OWN_ID}/schedules`, (init) => apiResponse(200, {
        specialistId: OWN_ID,
        schedules: JSON.parse(String(init?.body)).schedules.map((slot: object, index: number) => ({ id: `n${index}`, ...slot, startTime: `${(slot as { startTime: string }).startTime}:00`, endTime: `${(slot as { endTime: string }).endTime}:00` })),
      }))
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByText('09:00 – 13:00')

      await user.click(screen.getByRole('button', { name: 'Editar horario' }))
      await user.click(screen.getByRole('button', { name: 'Quitar tramo 2 de Lunes' }))
      await user.click(screen.getByRole('button', { name: 'Agregar tramo a Viernes' }))
      fireEvent.change(screen.getByLabelText('Viernes: hora de inicio 1'), { target: { value: '10:00' } })
      fireEvent.change(screen.getByLabelText('Viernes: hora de fin 1'), { target: { value: '13:30' } })
      await user.click(screen.getByRole('button', { name: 'Guardar horario' }))

      expect(await screen.findByText('Horario guardado correctamente.')).toBeInTheDocument()
      expect(calls_('PUT', `/specialists/${OWN_ID}/schedules`)[0].body).toEqual({
        schedules: [
          { dayOfWeek: 1, startTime: '08:00', endTime: '12:00' },
          { dayOfWeek: 3, startTime: '09:00', endTime: '13:00' },
          { dayOfWeek: 5, startTime: '10:00', endTime: '13:30' },
        ],
      })
      expect(screen.getByText('10:00 – 13:30')).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Guardar horario' })).not.toBeInTheDocument()
    })

    it('valida los tramos antes de enviar', async () => {
      defaultApi()
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByText('09:00 – 13:00')

      await user.click(screen.getByRole('button', { name: 'Editar horario' }))
      fireEvent.change(screen.getByLabelText('Lunes: hora de fin 1'), { target: { value: '07:00' } })
      fireEvent.change(screen.getByLabelText('Lunes: hora de inicio 2'), { target: { value: '16:00' } })
      fireEvent.change(screen.getByLabelText('Lunes: hora de fin 2'), { target: { value: '15:00' } })
      await user.click(screen.getByRole('button', { name: 'Guardar horario' }))

      expect(await screen.findByText('Lunes: La hora de inicio debe ser anterior a la hora de fin.')).toBeInTheDocument()
      expect(calls_('PUT', `/specialists/${OWN_ID}/schedules`)).toHaveLength(0)
    })

    it('muestra el rechazo del servidor y conserva lo editado', async () => {
      defaultApi()
      on('PUT', `/specialists/${OWN_ID}/schedules`, apiResponse(409, { detail: 'Schedule slots overlap on day 1 around 08:00-12:00' }))
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByText('09:00 – 13:00')

      await user.click(screen.getByRole('button', { name: 'Editar horario' }))
      await user.click(screen.getByRole('button', { name: 'Guardar horario' }))

      expect(await screen.findByText(/Hay tramos que se cruzan en el mismo día/)).toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Guardar horario' })).toBeInTheDocument()
    })

    it('cancela la edición sin enviar nada', async () => {
      defaultApi()
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByText('09:00 – 13:00')

      await user.click(screen.getByRole('button', { name: 'Editar horario' }))
      await user.click(screen.getByRole('button', { name: 'Agregar tramo a Domingo' }))
      const form = screen.getByRole('button', { name: 'Guardar horario' }).closest('form') as HTMLElement
      await user.click(within(form).getByRole('button', { name: 'Cancelar' }))

      expect(screen.getAllByText('Sin atención')).toHaveLength(5)
      expect(calls_('PUT', `/specialists/${OWN_ID}/schedules`)).toHaveLength(0)
    })

    it('muestra el error de carga y permite reintentar', async () => {
      defaultApi()
      on('GET', `/specialists/${OWN_ID}/schedules`, apiResponse(500, { detail: 'boom' }))
      const user = userEvent.setup({ delay: null })
      await openProfile()

      const alert = (await screen.findAllByRole('alert'))[0]
      expect(alert).toHaveTextContent('No pudimos completar la operación.')
      on('GET', `/specialists/${OWN_ID}/schedules`, apiResponse(200, { specialistId: OWN_ID, schedules: SLOTS }))
      await user.click(within(alert).getByRole('button', { name: 'Reintentar' }))
      expect(await screen.findByText('09:00 – 13:00')).toBeInTheDocument()
    })
  })

  describe('bloqueos', () => {
    it('lista los bloqueos activos y permite ver los liberados', async () => {
      defaultApi()
      const user = userEvent.setup({ delay: null })
      await openProfile()

      const table = await screen.findByRole('table', { name: 'Bloqueos' })
      expect(within(table).getByText('Cirugía')).toBeInTheDocument()
      expect(within(table).getByText('Cirugía de catarata')).toBeInTheDocument()
      expect(within(table).queryByText('Capacitación')).not.toBeInTheDocument()

      await user.selectOptions(screen.getByLabelText('Estado'), 'RELEASED')
      expect(within(screen.getByRole('table', { name: 'Bloqueos' })).getByText('Capacitación')).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /Liberar bloqueo/ })).not.toBeInTheDocument()
    })

    it('muestra el estado vacío', async () => {
      defaultApi(SLOTS, [])
      await openProfile()

      expect(await screen.findByText('No hay información para mostrar.')).toBeInTheDocument()
    })

    it('crea un bloqueo con instantes UTC y lo agrega a la lista', async () => {
      defaultApi(SLOTS, [])
      on('POST', `/specialists/${OWN_ID}/blocks`, (init) => apiResponse(201, {
        ...BLOCKS[0], ...JSON.parse(String(init?.body)), id: 'new-block',
      }))
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByText('No hay información para mostrar.')

      await user.click(screen.getByRole('button', { name: 'Nuevo bloqueo' }))
      const dialog = await screen.findByRole('dialog')
      await user.selectOptions(within(dialog).getByLabelText('Tipo'), 'ABSENCE')
      fireEvent.change(within(dialog).getByLabelText('Desde'), { target: { value: '2026-12-24T08:00' } })
      fireEvent.change(within(dialog).getByLabelText('Hasta'), { target: { value: '2026-12-24T12:00' } })
      await user.type(within(dialog).getByLabelText('Motivo (opcional)'), 'Congreso')
      await user.click(within(dialog).getByRole('button', { name: 'Crear bloqueo' }))

      expect(await screen.findByText('Bloqueo creado correctamente.')).toBeInTheDocument()
      expect(calls_('POST', `/specialists/${OWN_ID}/blocks`)[0].body).toEqual({
        blockType: 'ABSENCE',
        startAt: new Date('2026-12-24T08:00').toISOString(),
        endAt: new Date('2026-12-24T12:00').toISOString(),
        reason: 'Congreso',
      })
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
      expect(within(screen.getByRole('table', { name: 'Bloqueos' })).getByText('Congreso')).toBeInTheDocument()
    })

    it('valida el formulario del bloqueo antes de enviar', async () => {
      defaultApi()
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByRole('table', { name: 'Bloqueos' })

      await user.click(screen.getByRole('button', { name: 'Nuevo bloqueo' }))
      const dialog = await screen.findByRole('dialog')
      await user.click(within(dialog).getByRole('button', { name: 'Crear bloqueo' }))
      expect(within(dialog).getByText('Elige el tipo de bloqueo.')).toBeInTheDocument()
      expect(within(dialog).getByText('Ingresa la fecha y hora de inicio.')).toBeInTheDocument()

      await user.selectOptions(within(dialog).getByLabelText('Tipo'), 'OTHER')
      fireEvent.change(within(dialog).getByLabelText('Desde'), { target: { value: '2026-12-24T12:00' } })
      fireEvent.change(within(dialog).getByLabelText('Hasta'), { target: { value: '2026-12-24T08:00' } })
      await user.click(within(dialog).getByRole('button', { name: 'Crear bloqueo' }))
      expect(within(dialog).getByText('El fin debe ser posterior al inicio.')).toBeInTheDocument()
      expect(calls_('POST', `/specialists/${OWN_ID}/blocks`)).toHaveLength(0)
    })

    it('muestra el cruce con otro bloqueo dentro del diálogo y lo mantiene abierto', async () => {
      defaultApi()
      on('POST', `/specialists/${OWN_ID}/blocks`, apiResponse(409, { detail: 'The time range overlaps an active block of specialist x' }))
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByRole('table', { name: 'Bloqueos' })

      await user.click(screen.getByRole('button', { name: 'Nuevo bloqueo' }))
      const dialog = await screen.findByRole('dialog')
      await user.selectOptions(within(dialog).getByLabelText('Tipo'), 'SURGERY')
      fireEvent.change(within(dialog).getByLabelText('Desde'), { target: { value: '2026-12-20T09:00' } })
      fireEvent.change(within(dialog).getByLabelText('Hasta'), { target: { value: '2026-12-20T10:00' } })
      await user.click(within(dialog).getByRole('button', { name: 'Crear bloqueo' }))

      expect(await within(dialog).findByText('Ese rango se cruza con otro bloqueo activo.')).toBeInTheDocument()
      expect(screen.getByRole('dialog')).toBeInTheDocument()
    })

    it('libera un bloqueo después de confirmar y lo mueve a liberados', async () => {
      defaultApi()
      on('DELETE', `/specialists/${OWN_ID}/blocks/${BLOCK_ID}`, apiResponse(200, { ...BLOCKS[0], status: 'RELEASED', releasedAt: '2026-12-13T09:00:00Z' }))
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByRole('table', { name: 'Bloqueos' })

      await user.click(screen.getByRole('button', { name: /Liberar bloqueo/ }))
      const dialog = await screen.findByRole('dialog')
      expect(dialog).toHaveTextContent('esas horas volverán a estar disponibles')
      await user.click(within(dialog).getByRole('button', { name: 'Liberar' }))

      expect(await screen.findByText('Bloqueo liberado correctamente.')).toBeInTheDocument()
      expect(calls_('DELETE', `/specialists/${OWN_ID}/blocks/${BLOCK_ID}`)).toHaveLength(1)
      expect(screen.getByText('No hay información para mostrar.')).toBeInTheDocument()
    })

    it('muestra el error al liberar dentro del diálogo', async () => {
      defaultApi()
      on('DELETE', `/specialists/${OWN_ID}/blocks/${BLOCK_ID}`, apiResponse(404, { detail: 'Schedule block not found' }))
      const user = userEvent.setup({ delay: null })
      await openProfile()
      await screen.findByRole('table', { name: 'Bloqueos' })

      await user.click(screen.getByRole('button', { name: /Liberar bloqueo/ }))
      await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Liberar' }))

      expect(await within(screen.getByRole('dialog')).findByRole('alert'))
        .toHaveTextContent('No encontramos la información.')
    })
  })
})
