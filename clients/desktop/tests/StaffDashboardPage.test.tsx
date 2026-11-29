import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setStaffSession, STAFF_SESSION_KEY } from '../src/services/session'
import { AppRoutes } from '../src/routes/AppRoutes'

const fetchMock = vi.fn()

function apiResponse(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
  } as Response
}

function renderApp(path = '/panel') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AppRoutes />
    </MemoryRouter>,
  )
}

describe('Vistas basadas en rol y cambio de cuenta en Electron (AUTH-DOC-03)', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('fetch', fetchMock)
    sessionStorage.clear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('bloquea el acceso no autenticado y redirige al login del personal', () => {
    renderApp()

    expect(screen.getByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('muestra la pantalla Recepción para el rol RECEPTIONIST', () => {
    setStaffSession({
      token: 'session-token-123',
      name: 'Elena Ruiz',
      username: 'elena.ruiz',
      role: 'RECEPTIONIST',
    })
    renderApp()

    expect(screen.getByRole('heading', { name: 'Recepción' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Elena Ruiz')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('elena.ruiz')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Recepcionista')
  })

  it('muestra la pantalla Administración para el rol ADMINISTRATOR', () => {
    setStaffSession({
      token: 'session-admin',
      name: 'Lucía Torres',
      username: 'lucia.torres',
      role: 'ADMINISTRATOR',
    })
    renderApp()

    expect(screen.getByRole('heading', { name: 'Administración' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Lucía Torres')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('lucia.torres')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Administrador')
  })

  it('muestra la pantalla Especialista para el rol OPHTHALMOLOGIST', () => {
    setStaffSession({
      token: 'session-ophth',
      name: 'Diego León',
      username: 'diego.leon',
      role: 'OPHTHALMOLOGIST',
    })
    renderApp()

    expect(screen.getByRole('heading', { name: 'Especialista' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Diego León')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('diego.leon')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Oftalmólogo')
  })

  it('cierra sesión con POST /api/auth/logout, limpia la sesión y vuelve a login', async () => {
    setStaffSession({
      token: 'valid-staff-token',
      name: 'Lucía Torres',
      username: 'lucia.torres',
      role: 'ADMINISTRATOR',
    })
    fetchMock.mockResolvedValueOnce(apiResponse(204, null))
    const user = userEvent.setup()
    renderApp()

    expect(screen.getByRole('heading', { name: 'Administración' })).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(sessionStorage.getItem(STAFF_SESSION_KEY)).toBeNull()
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('/logout'),
      expect.objectContaining({
        method: 'POST',
        headers: expect.objectContaining({
          Authorization: 'Bearer valid-staff-token',
        }),
      }),
    )
  })

  it('conserva la sesión si el servidor rechaza el logout', async () => {
    setStaffSession({
      token: 'valid-staff-token',
      name: 'Diego León',
      username: 'diego.leon',
      role: 'OPHTHALMOLOGIST',
    })
    fetchMock.mockResolvedValueOnce(apiResponse(500, { code: 'SERVER_ERROR' }))
    const user = userEvent.setup()
    renderApp()

    await user.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    expect(
      await screen.findByText('No pudimos cerrar la sesión. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Especialista' })).toBeInTheDocument()
    expect(sessionStorage.getItem(STAFF_SESSION_KEY)).not.toBeNull()
  })

  it('permite alternar cuentas de personal en estación compartida', async () => {
    const user = userEvent.setup()

    // 1. Primer funcionario: Recepción (Elena Ruiz)
    setStaffSession({
      token: 'recep-token',
      name: 'Elena Ruiz',
      username: 'elena.ruiz',
      role: 'RECEPTIONIST',
    })
    renderApp('/panel')

    expect(screen.getByRole('heading', { name: 'Recepción' })).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Elena Ruiz')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Recepcionista')

    // 2. Cierra sesión
    fetchMock.mockResolvedValueOnce(apiResponse(204, null))
    await user.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    // 3. Regresa a pantalla de login del personal
    expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(sessionStorage.getItem(STAFF_SESSION_KEY)).toBeNull()

    // 4. Segundo funcionario inicia sesión: Especialista (Diego León)
    fetchMock.mockResolvedValueOnce(
      apiResponse(200, {
        token: 'ophth-token',
        name: 'Diego León',
        username: 'diego.leon',
        role: 'OPHTHALMOLOGIST',
      }),
    )

    await user.type(screen.getByLabelText('Nombre de usuario'), 'diego.leon')
    await user.type(screen.getByLabelText('Contraseña'), 'DiegoSecure123!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    // 5. Verifica que ahora ve los datos del segundo funcionario (Especialista)
    expect(await screen.findByRole('heading', { name: 'Especialista' })).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Diego León')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('diego.leon')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Oftalmólogo')
  })
})
