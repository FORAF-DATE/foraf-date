import '@testing-library/jest-dom/vitest'
import { render, screen, waitFor } from '@testing-library/react'
import { act } from 'react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PRICE_STREAM, SESSION_STREAM, type AgendaStreamMessage } from '../shared/bridge'
import AppRouter from '../src/routes/AppRouter'

const fetchMock = vi.fn()
let listener: (message: AgendaStreamMessage) => void
const closeStream = vi.fn()
const openStream = vi.fn((_target: string | null, onMessage: (message: AgendaStreamMessage) => void) => {
  listener = onMessage
  return closeStream
})
let sessionValid = true

function apiResponse(status: number, body: unknown): Response {
  return { ok: status >= 200 && status < 300, status, json: async () => body } as Response
}

describe('La sesión del personal se cierra en tiempo real (INFRA-DIR-01-06)', () => {
  beforeEach(() => {
    sessionValid = true
    fetchMock.mockReset()
    fetchMock.mockImplementation(async (url: string) => {
      if (url.endsWith('/staff/me')) {
        return sessionValid
          ? apiResponse(200, { username: 'recepcion.foraf', role: 'RECEPTIONIST' })
          : apiResponse(401, { code: 'SESSION_INVALID' })
      }
      return apiResponse(sessionValid ? 204 : 401, null)
    })
    vi.stubGlobal('fetch', fetchMock)
    vi.stubGlobal('staffStream', { open: openStream })
    closeStream.mockClear()
    openStream.mockClear()
    window.staffStream = { open: openStream } as unknown as typeof window.staffStream
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    delete window.staffStream
  })

  function renderPanel() {
    return render(
      <MemoryRouter initialEntries={['/panel']}>
        <AppRouter />
      </MemoryRouter>,
    )
  }

  it('abre el canal de sesión al entrar y vuelve al ingreso con el aviso cuando el servidor lo cierra', async () => {
    renderPanel()
    await screen.findByRole('button', { name: 'Cerrar sesión' })
    // The effect that opens the stream runs right after the screen appears.
    await waitFor(() => expect(openStream).toHaveBeenCalledWith(SESSION_STREAM, expect.any(Function)))

    sessionValid = false
    act(() => listener({ type: 'update' }))

    expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(screen.getByText(/tu acceso fue desactivado o venció/i)).toBeInTheDocument()
    // The stream closes when the signed-in screen unmounts, which can finish after the sign-in screen shows.
    await waitFor(() => expect(closeStream).toHaveBeenCalled())
  })

  it('con el precio puesto no sigue el precio, para que nada más decida cómo se informa el cierre de sesión', async () => {
    fetchMock.mockImplementation(async (url: string) => (url.endsWith('/staff/me')
      ? apiResponse(200, { username: 'recepcion.foraf', role: 'RECEPTIONIST' })
      : apiResponse(200, { price: 15, updatedAt: '2026-12-01T10:00:00Z' })))
    renderPanel()
    await waitFor(() => expect(openStream).toHaveBeenCalledWith(SESSION_STREAM, expect.any(Function)))
    await waitFor(() => expect(screen.queryByText('Cargando…')).not.toBeInTheDocument())

    expect(openStream).not.toHaveBeenCalledWith(PRICE_STREAM, expect.any(Function))
  })

  it('no saca a la persona si el canal se reconecta y la sesión sigue vigente', async () => {
    renderPanel()
    await screen.findByRole('button', { name: 'Cerrar sesión' })
    await waitFor(() => expect(openStream).toHaveBeenCalled())

    // The stream drops and the connection opens again: the client asks the server whether the session is still valid.
    act(() => listener({ type: 'closed' }))
    act(() => listener({ type: 'open' }))

    await waitFor(() => expect(fetchMock.mock.calls.filter(([url]) => String(url).endsWith('/staff/me')).length).toBeGreaterThan(1))
    expect(screen.getByRole('button', { name: 'Cerrar sesión' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Acceso del personal' })).not.toBeInTheDocument()
  })
})
