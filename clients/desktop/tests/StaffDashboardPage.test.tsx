import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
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
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
    sessionStorage.clear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('bloquea el acceso no autenticado y redirige al login del personal', async () => {
    fetchMock.mockResolvedValue(apiResponse(401, { code: 'SESSION_REQUIRED' }))
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining('/staff/me'), expect.objectContaining({ credentials: 'include' }))
  })

  it('muestra la pantalla Recepción para el rol RECEPTIONIST', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, {

      name: 'Elena Ruiz',
      username: 'elena.ruiz',
      role: 'RECEPTIONIST',
    }))
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Recepción' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Elena Ruiz')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('elena.ruiz')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Recepcionista')
  })

  it('muestra la pantalla Administración para el rol ADMINISTRATOR', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, {

      name: 'Lucía Torres',
      username: 'lucia.torres',
      role: 'ADMINISTRATOR',
    }))
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Administración' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Lucía Torres')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('lucia.torres')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Administrador')
  })

  it('muestra la pantalla Especialista para el rol OPHTHALMOLOGIST', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, {

      name: 'Diego León',
      username: 'diego.leon',
      role: 'OPHTHALMOLOGIST',
    }))
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Especialista' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Diego León')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('diego.leon')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Oftalmólogo')
  })

  it('cierra sesión con POST /api/auth/logout, limpia la sesión y vuelve a login', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, {

      name: 'Lucía Torres',
      username: 'lucia.torres',
      role: 'ADMINISTRATOR',
    }))
    fetchMock.mockResolvedValueOnce(apiResponse(204, null))
    const user = userEvent.setup()
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Administración' })).toBeInTheDocument()

    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.staff.session')).toBeNull()
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('/logout'),
      expect.objectContaining({
        method: 'POST',
        headers: expect.objectContaining({
          'X-Session-Request': '1',
        }),
      }),
    )
  })

  it('conserva la sesión si el servidor rechaza el logout', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, {

      name: 'Diego León',
      username: 'diego.leon',
      role: 'OPHTHALMOLOGIST',
    }))
    fetchMock.mockResolvedValueOnce(apiResponse(500, { code: 'SERVER_ERROR' }))
    const user = userEvent.setup()
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))

    expect(
      await screen.findByText('No pudimos cerrar la sesión. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Especialista' })).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.staff.session')).toBeNull()
  })

  it('permite alternar cuentas de personal en estación compartida', async () => {
    const user = userEvent.setup()

    // 1. Primer funcionario: Recepción (Elena Ruiz)
    fetchMock.mockResolvedValueOnce(apiResponse(200, {

      name: 'Elena Ruiz',
      username: 'elena.ruiz',
      role: 'RECEPTIONIST',
    }))
    renderApp('/panel')

    expect(await screen.findByRole('heading', { name: 'Recepción' })).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Elena Ruiz')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Recepcionista')

    // 2. Cierra sesión
    fetchMock.mockResolvedValueOnce(apiResponse(204, null))
    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))

    // 3. Regresa a pantalla de login del personal
    expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.staff.session')).toBeNull()

    // 4. Segundo funcionario inicia sesión: Especialista (Diego León)
    fetchMock.mockResolvedValue(
      apiResponse(200, {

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
