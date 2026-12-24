import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CONNECTION_ERROR_MESSAGE } from '../src/utils/apiErrors'
import AppRouter from '../src/routes/AppRouter'

const fetchMock = vi.fn()

function apiResponse(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
  } as Response
}

function renderApp(path = '/iniciar-sesion') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AppRouter />
    </MemoryRouter>,
  )
}

async function fillSignInForm(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('Nombre de usuario'), 'ana.vera')
  await user.type(screen.getByLabelText('Contraseña'), 'Example password 42')
}

describe('Inicio de sesión de pacientes', () => {
  beforeEach(() => {
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
    sessionStorage.clear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('muestra los textos y el enlace de registro de la vista', () => {
    renderApp()

    const heading = screen.getByRole('heading', { name: 'Iniciar sesión' })
    expect(heading).toBeInTheDocument()
    expect(heading.closest('.card')).toHaveClass('card-full-page')
    expect(screen.getByText('Entra con tu usuario y contraseña.')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('Ingresa tu usuario')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('Ingresa tu contraseña')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Ingresar' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '¿Primera vez? Crear cuenta' })).toHaveAttribute(
      'href',
      '/registro',
    )
  })

  it('usa la sesión del servidor y abre la vista privada con el usuario', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillSignInForm(user)
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    // The loading screen has the same title: wait for the account.
    expect(await screen.findByText('ana.vera')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Bienvenido/a' })).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.patient.token')).toBeNull()
    expect(fetchMock).toHaveBeenNthCalledWith(
      1,
      '/api/auth/patients/login',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({ username: 'ana.vera', password: 'Example password 42' }),
      }),
    )
    expect(fetchMock).toHaveBeenNthCalledWith(
      2,
      '/api/auth/patients/me',
      expect.objectContaining({ credentials: 'include' }),
    )
  })

  it('muestra credenciales incorrectas sin salir del sign-in', async () => {
    fetchMock.mockResolvedValue(apiResponse(422, { code: 'INVALID_CREDENTIALS' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillSignInForm(user)
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(
      await screen.findByText('El usuario o la contraseña no son correctos.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.patient.token')).toBeNull()
  })

  it('muestra el estado de activación pendiente', async () => {
    fetchMock.mockResolvedValue(apiResponse(403, { code: 'ACCOUNT_INACTIVE' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillSignInForm(user)
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByText('Activa tu cuenta para continuar.')).toBeInTheDocument()
  })

  it('muestra una cuenta deshabilitada', async () => {
    fetchMock.mockResolvedValue(apiResponse(403, { code: 'ACCOUNT_DISABLED' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillSignInForm(user)
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(
      await screen.findByText('Tu cuenta no está disponible. Contacta al soporte.'),
    ).toBeInTheDocument()
  })

  it('valida los campos vacíos sin llamar a la API', async () => {
    const user = userEvent.setup({ delay: null })
    renderApp()

    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByText('Ingresa tu usuario.')).toBeInTheDocument()
    expect(screen.getByText('Ingresa tu contraseña.')).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('reintenta tras un fallo de conexión sin perder el usuario', async () => {
    fetchMock.mockRejectedValueOnce(new Error('network down'))
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillSignInForm(user)
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByText(CONNECTION_ERROR_MESSAGE)).toBeInTheDocument()
    expect(screen.getByLabelText('Nombre de usuario')).toHaveValue('ana.vera')

    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    // The loading screen has the same title: wait for the account.
    expect(await screen.findByText('ana.vera')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Bienvenido/a' })).toBeInTheDocument()
  })

  it('redirige al sign-in cuando la sesión expiró', async () => {
    fetchMock.mockResolvedValue(apiResponse(401, { code: 'SESSION_EXPIRED' }))
    renderApp('/bienvenida')

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(await screen.findByText('Tu sesión expiró. Ingresa de nuevo.')).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.patient.token')).toBeNull()
  })
})
