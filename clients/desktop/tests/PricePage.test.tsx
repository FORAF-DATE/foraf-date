import '@testing-library/jest-dom/vitest'
import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AppRouter from '../src/routes/AppRouter'

const fetchMock = vi.fn()

const staff = { username: 'rosa.velez' }

function apiResponse(status: number, body: unknown): Response {
  return { ok: status >= 200 && status < 300, status, json: async () => body } as Response
}

type Respond = (init: RequestInit | undefined) => Response | Promise<Response>
let routes: Array<{ method: string; suffix: string; respond: Respond }> = []
let calls: Array<{ method: string; url: string; body: unknown }> = []

function on(method: string, suffix: string, respond: Respond | Response) {
  routes.unshift({ method, suffix, respond: typeof respond === 'function' ? respond : () => respond })
}

function priceCalls(method?: string) {
  return calls.filter((call) => call.url.endsWith('/api/v1/catalog/price') && (method === undefined || call.method === method))
}

function defaultApi(role: string) {
  on('GET', '/staff/me', apiResponse(200, { ...staff, role }))
  on('GET', '/api/v1/catalog/price', apiResponse(200, { price: 25, updatedBy: 'system', updatedAt: '2026-12-12T15:00:00Z' }))
}

async function openPrice() {
  render(
    <MemoryRouter initialEntries={['/precio']}>
      <AppRouter />
    </MemoryRouter>,
  )
  expect(await screen.findByRole('heading', { name: 'Precio de los servicios' })).toBeInTheDocument()
}

describe('Precio único de los servicios en Electron Desktop (SRVC-FE-01)', () => {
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

  it.each(['ADMINISTRATOR', 'RECEPTIONIST'])('muestra el precio actual al rol %s', async (role) => {
    defaultApi(role)
    await openPrice()

    expect(await screen.findByTestId('current-price')).toHaveTextContent(/25[.,]00/)
    expect(screen.getByText(/Última actualización/)).toBeInTheDocument()
  })

  it.each(['ADMINISTRATOR', 'RECEPTIONIST'])('obliga al rol %s a poner el precio antes de continuar', async (role) => {
    const user = userEvent.setup()
    defaultApi(role)
    on('GET', '/api/v1/catalog/price', apiResponse(200, { price: 0, updatedBy: 'system', updatedAt: '2026-12-12T15:00:00Z' }))
    on('PUT', '/api/v1/catalog/price', apiResponse(200, { price: 20, updatedBy: 'rosa.velez', updatedAt: '2026-12-13T15:00:00Z' }))

    render(
      <MemoryRouter initialEntries={['/precio']}>
        <AppRouter />
      </MemoryRouter>,
    )
    expect(await screen.findByRole('heading', { name: 'Establece el precio de los servicios' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Precio de los servicios' })).not.toBeInTheDocument()

    await user.type(screen.getByLabelText('Nuevo precio (USD)'), '20')
    await user.click(screen.getByRole('button', { name: 'Guardar precio' }))

    expect(await screen.findByRole('heading', { name: 'Precio de los servicios' })).toBeInTheDocument()
  })

  it('bloquea el precio a otros roles sin llamar a la API', async () => {
    defaultApi('OPHTHALMOLOGIST')
    render(
      <MemoryRouter initialEntries={['/precio']}>
        <AppRouter />
      </MemoryRouter>,
    )

    expect(await screen.findByRole('alert')).toHaveTextContent('No tienes acceso a esta sección.')
    expect(screen.getByRole('link', { name: 'Volver al inicio' })).toHaveAttribute('href', '/panel')
    expect(priceCalls()).toHaveLength(0)
  })

  it('cambia el precio, muestra el nuevo valor y limpia el campo', async () => {
    defaultApi('RECEPTIONIST')
    on('PUT', '/api/v1/catalog/price', (init) => apiResponse(200, {
      price: JSON.parse(String(init?.body)).price, updatedBy: 'rosa', updatedAt: '2026-12-12T16:00:00Z',
    }))
    const user = userEvent.setup({ delay: null })
    await openPrice()
    await screen.findByTestId('current-price')

    await user.type(screen.getByLabelText('Nuevo precio (USD)'), '30,5')
    await user.click(screen.getByRole('button', { name: 'Guardar precio' }))

    expect(await screen.findByText('Precio actualizado correctamente.')).toBeInTheDocument()
    expect(priceCalls('PUT')[0].body).toEqual({ price: 30.5 })
    expect(screen.getByTestId('current-price')).toHaveTextContent(/30[.,]50/)
    expect(screen.getByLabelText('Nuevo precio (USD)')).toHaveValue('')
  })

  it('valida el precio antes de enviar', async () => {
    defaultApi('ADMINISTRATOR')
    const user = userEvent.setup({ delay: null })
    await openPrice()
    await screen.findByTestId('current-price')

    await user.click(screen.getByRole('button', { name: 'Guardar precio' }))
    expect(screen.getByText('Ingresa el precio.')).toBeInTheDocument()

    await user.type(screen.getByLabelText('Nuevo precio (USD)'), '1.234')
    await user.click(screen.getByRole('button', { name: 'Guardar precio' }))
    expect(screen.getByText('Ingresa un precio válido, de 0 a 99999999.99, con hasta 2 decimales.')).toBeInTheDocument()
    expect(screen.getByLabelText('Nuevo precio (USD)')).toHaveAttribute('aria-invalid', 'true')
    expect(priceCalls('PUT')).toHaveLength(0)
  })

  it('muestra el rechazo del servidor y conserva lo escrito', async () => {
    defaultApi('RECEPTIONIST')
    on('PUT', '/api/v1/catalog/price', apiResponse(403, { detail: 'Forbidden' }))
    const user = userEvent.setup({ delay: null })
    await openPrice()
    await screen.findByTestId('current-price')

    await user.type(screen.getByLabelText('Nuevo precio (USD)'), '40')
    await user.click(screen.getByRole('button', { name: 'Guardar precio' }))

    expect(await screen.findByText('No tienes permiso para realizar esta acción.')).toBeInTheDocument()
    expect(screen.getByLabelText('Nuevo precio (USD)')).toHaveValue('40')
    expect(screen.getByTestId('current-price')).toHaveTextContent(/25[.,]00/)
  })

  it('muestra el precio y la fecha cambiados en otro equipo sin borrar lo que se escribe', async () => {
    let notify: (message: { type: 'update' }) => void = () => {}
    // The layout also follows the session; this test only drives the price stream.
    const open = vi.fn((target: string | null, listener: typeof notify) => { if (target === 'price') notify = listener; return () => {} })
    window.staffStream = { open }
    defaultApi('RECEPTIONIST')
    const user = userEvent.setup({ delay: null })
    await openPrice()
    await screen.findByTestId('current-price')
    const firstUpdate = screen.getByText(/Última actualización/).textContent
    await user.type(screen.getByLabelText('Nuevo precio (USD)'), '40')

    on('GET', '/api/v1/catalog/price', apiResponse(200, { price: 32, updatedBy: 'admin', updatedAt: '2026-12-13T15:00:00Z' }))
    act(() => notify({ type: 'update' }))

    await waitFor(() => expect(screen.getByTestId('current-price')).toHaveTextContent(/32[.,]00/))
    expect(open).toHaveBeenCalledWith('price', expect.any(Function))
    expect(screen.getByText(/Última actualización/).textContent).not.toBe(firstUpdate)
    expect(screen.getByLabelText('Nuevo precio (USD)')).toHaveValue('40')
    delete window.staffStream
  })

  it('reintenta tras un fallo de conexión al cargar', async () => {
    defaultApi('ADMINISTRATOR')
    let attempts = 0
    on('GET', '/api/v1/catalog/price', () => {
      attempts += 1
      // The first read is the one that checks a price exists; the second is the page's.
      if (attempts <= 2) throw new TypeError('Failed to fetch')
      return apiResponse(200, { price: 25, updatedBy: 'system', updatedAt: '2026-12-12T15:00:00Z' })
    })
    const user = userEvent.setup({ delay: null })
    await openPrice()

    expect(await screen.findByText('No pudimos conectar con FORAF-DATE. Revisa tu conexión e inténtalo de nuevo.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByTestId('current-price')).toHaveTextContent(/25[.,]00/)
  })
})
