import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CONNECTION_ERROR_MESSAGE } from '../src/services/authApi'
import { TOKEN_KEY } from '../src/services/session'
import { AppRoutes } from '../src/routes/AppRoutes'

const fetchMock = vi.fn()

function apiResponse(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
  } as Response
}

function renderApp(path = '/bienvenida') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AppRoutes />
    </MemoryRouter>,
  )
}

describe('Vista privada del paciente', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('fetch', fetchMock)
    sessionStorage.clear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('redirige al sign-in si no hay sesión', () => {
    renderApp()

    expect(screen.getByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('muestra el usuario autenticado', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Bienvenida, ana.vera' })).toBeInTheDocument()
    expect(screen.getByText('ana.vera')).toBeInTheDocument()
    expect(screen.getByText('USUARIO')).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/auth/patients/me',
      expect.objectContaining({ headers: { Authorization: 'Bearer opaque-token' } }),
    )
  })

  it('cierra sesión, revoca el token y vuelve al sign-in', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockResolvedValueOnce(apiResponse(204, undefined))
    const user = userEvent.setup()
    renderApp()

    await screen.findByRole('heading', { name: 'Bienvenida, ana.vera' })
    await user.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(sessionStorage.getItem(TOKEN_KEY)).toBeNull()
    expect(fetchMock).toHaveBeenNthCalledWith(
      2,
      '/api/auth/logout',
      expect.objectContaining({
        method: 'POST',
        headers: { Authorization: 'Bearer opaque-token' },
      }),
    )
  })

  it('conserva la sesión si el servidor rechaza el sign-out', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockResolvedValueOnce(apiResponse(500, { code: 'INTERNAL_ERROR' }))
    const user = userEvent.setup()
    renderApp()

    await screen.findByRole('heading', { name: 'Bienvenida, ana.vera' })
    await user.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    expect(
      await screen.findByText('No pudimos cerrar la sesión. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Bienvenida, ana.vera' })).toBeInTheDocument()
    expect(sessionStorage.getItem(TOKEN_KEY)).toBe('opaque-token')
  })

  it('conserva la sesión si falla la conexión al cerrar', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockRejectedValueOnce(new Error('network down'))
    const user = userEvent.setup()
    renderApp()

    await screen.findByRole('heading', { name: 'Bienvenida, ana.vera' })
    await user.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    expect(
      await screen.findByText('No pudimos cerrar la sesión. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(sessionStorage.getItem(TOKEN_KEY)).toBe('opaque-token')
  })

  it('permite reintentar si falla la conexión al cargar la identidad', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockRejectedValueOnce(new Error('network down'))
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    const user = userEvent.setup()
    renderApp()

    expect(await screen.findByText(CONNECTION_ERROR_MESSAGE)).toBeInTheDocument()
    expect(sessionStorage.getItem(TOKEN_KEY)).toBe('opaque-token')

    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('heading', { name: 'Bienvenida, ana.vera' })).toBeInTheDocument()
  })

  it('redirige con un mensaje si el token es inválido', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValue(apiResponse(401, { code: 'SESSION_INVALID' }))
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(
      await screen.findByText('No pudimos cargar tu cuenta. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(sessionStorage.getItem(TOKEN_KEY)).toBeNull()
  })
})
