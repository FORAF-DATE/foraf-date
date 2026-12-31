import '@testing-library/jest-dom/vitest'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AppRouter from '../src/routes/AppRouter'

const fetchMock = vi.fn()

function apiResponse(status: number, body: unknown): Response {
  return { ok: status >= 200 && status < 300, status, json: async () => body } as Response
}

type Respond = (init: RequestInit | undefined) => Response | Promise<Response>
let routes: Array<{ method: string; suffix: string; respond: Respond }> = []
let calls: Array<{ method: string; url: string; body: unknown }> = []

function on(method: string, suffix: string, respond: Respond | Response) {
  routes.unshift({ method, suffix, respond: typeof respond === 'function' ? respond : () => respond })
}

const RECEPTIONIST = { username: 'recepcion.foraf', displayName: 'recepcion.foraf', role: 'RECEPTIONIST', enabled: true }
const SPECIALIST = { username: 'oftalmologia1.foraf', displayName: 'oftalmologia1.foraf', role: 'OPHTHALMOLOGIST', enabled: true }

function defaultApi(role = 'ADMINISTRATOR') {
  on('GET', '/staff/me', apiResponse(200, { username: 'admin.foraf', role }))
  on('POST', '/staff/accounts/list', apiResponse(200, [RECEPTIONIST, SPECIALIST]))
}

async function openStaff() {
  render(
    <MemoryRouter initialEntries={['/personal']}>
      <AppRouter />
    </MemoryRouter>,
  )
  return screen.findByRole('heading', { name: 'Personal' })
}

async function unlock(user: ReturnType<typeof userEvent.setup>, password = 'Contraseña correcta 42') {
  await user.type(screen.getByLabelText('Tu contraseña'), password)
  await user.click(screen.getByRole('button', { name: 'Ver personal' }))
}

describe('Personal en Electron Desktop (INFRA-DIR-01-05)', () => {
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

  it('pide la contraseña antes de mostrar al personal y la envía en la consulta', async () => {
    defaultApi()
    const user = userEvent.setup({ delay: null })
    await openStaff()

    expect(screen.queryByRole('table')).not.toBeInTheDocument()
    await unlock(user)

    const table = await screen.findByRole('table', { name: 'Personal' })
    expect(within(table).getByText('Recepcionista')).toBeInTheDocument()
    expect(within(table).getByText('Oftalmólogo')).toBeInTheDocument()
    expect(calls.find((call) => call.url.endsWith('/staff/accounts/list'))?.body).toEqual({ password: 'Contraseña correcta 42' })
  })

  it('vuelve a pedir la contraseña cuando no es correcta', async () => {
    on('GET', '/staff/me', apiResponse(200, { username: 'admin.foraf', role: 'ADMINISTRATOR' }))
    on('POST', '/staff/accounts/list', apiResponse(422, { code: 'INVALID_CREDENTIALS', field: 'password' }))
    const user = userEvent.setup({ delay: null })
    await openStaff()

    await unlock(user, 'incorrecta')

    expect(await screen.findByRole('alert')).toHaveTextContent('La contraseña no es correcta.')
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('desactiva una cuenta tras confirmar y la muestra desactivada', async () => {
    defaultApi()
    on('POST', '/staff/accounts/oftalmologia1.foraf/disable', apiResponse(200, { ...SPECIALIST, enabled: false }))
    const user = userEvent.setup({ delay: null })
    await openStaff()
    await unlock(user)

    await user.click(await screen.findByRole('button', { name: 'Desactivar la cuenta de oftalmologia1.foraf' }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Desactivar' }))

    expect(await screen.findByText(`Desactivaste la cuenta de ${SPECIALIST.displayName} y se cerró la sesión de esa cuenta.`)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Activar la cuenta de oftalmologia1.foraf' })).toBeInTheDocument()
    expect(calls.find((call) => call.url.endsWith('/oftalmologia1.foraf/disable'))?.body)
      .toEqual({ password: 'Contraseña correcta 42' })
  })

  it('activa una cuenta desactivada', async () => {
    on('GET', '/staff/me', apiResponse(200, { username: 'admin.foraf', role: 'ADMINISTRATOR' }))
    on('POST', '/staff/accounts/list', apiResponse(200, [{ ...RECEPTIONIST, enabled: false }]))
    on('POST', '/staff/accounts/recepcion.foraf/enable', apiResponse(200, RECEPTIONIST))
    const user = userEvent.setup({ delay: null })
    await openStaff()
    await unlock(user)

    await user.click(await screen.findByRole('button', { name: 'Activar la cuenta de recepcion.foraf' }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Activar' }))

    expect(await screen.findByText(`Activaste la cuenta de ${RECEPTIONIST.displayName}.`)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Desactivar la cuenta de recepcion.foraf' })).toBeInTheDocument()
  })

  it('muestra el error del directorio dentro del diálogo y no cambia la cuenta', async () => {
    defaultApi()
    on('POST', '/staff/accounts/oftalmologia1.foraf/disable', apiResponse(403, { code: 'DIRECTORY_PERMISSION_DENIED' }))
    const user = userEvent.setup({ delay: null })
    await openStaff()
    await unlock(user)

    await user.click(await screen.findByRole('button', { name: 'Desactivar la cuenta de oftalmologia1.foraf' }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Desactivar' }))

    expect(await within(await screen.findByRole('dialog')).findByRole('alert'))
      .toHaveTextContent('El directorio no te permite cambiar esta cuenta.')
    expect(screen.getByRole('button', { name: 'Desactivar la cuenta de oftalmologia1.foraf' })).toBeInTheDocument()
  })

  it('no da acceso a quien no es administrador', async () => {
    defaultApi('RECEPTIONIST')
    await openStaff()

    expect(await screen.findByRole('alert')).toHaveTextContent('No tienes acceso a esta sección.')
    expect(calls.some((call) => call.url.endsWith('/staff/accounts/list'))).toBe(false)
  })
})
