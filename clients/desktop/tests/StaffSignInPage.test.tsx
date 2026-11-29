import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CONNECTION_ERROR_MESSAGE } from '../src/services/staffApi'
import { STAFF_SESSION_KEY } from '../src/services/session'
import { AppRoutes } from '../src/routes/AppRoutes'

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
      <AppRoutes />
    </MemoryRouter>,
  )
}

async function fillSignInForm(
  user: ReturnType<typeof userEvent.setup>,
  username = 'lucia.torres',
  password = 'Example password 42',
) {
  await user.type(screen.getByLabelText('Nombre de usuario'), username)
  await user.type(screen.getByLabelText('Contraseña'), password)
}

describe('Autenticación de personal en Electron Desktop (AUTH-DOC-03)', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('fetch', fetchMock)
    sessionStorage.clear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('muestra la estructura visual de acceso del personal y panel de roles', () => {
    renderApp()

    expect(screen.getByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(screen.getByText('Usa tu cuenta institucional.')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('Ingresa tu usuario')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('Ingresa tu contraseña')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Ingresar' })).toBeInTheDocument()

    // Panel de guía lateral "Acceso por rol"
    expect(screen.getByRole('heading', { name: 'Acceso por rol' })).toBeInTheDocument()
    expect(screen.getByText('Administración')).toBeInTheDocument()
    expect(screen.getByText('Administrador')).toBeInTheDocument()
    expect(screen.getByText('Recepción')).toBeInTheDocument()
    expect(screen.getByText('Recepcionista')).toBeInTheDocument()
    expect(screen.getByText('Especialista')).toBeInTheDocument()
    expect(screen.getByText('Oftalmólogo')).toBeInTheDocument()
    expect(screen.getByText('La cuenta del personal se habilita previamente.')).toBeInTheDocument()
  })

  it('valida los campos vacíos en el cliente sin llamar a la API', async () => {
    const user = userEvent.setup()
    renderApp()

    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByText('Ingresa tu usuario.')).toBeInTheDocument()
    expect(screen.getByText('Ingresa tu contraseña.')).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('inicia sesión como Administrador y muestra la pantalla Administración', async () => {
    fetchMock.mockResolvedValueOnce(
      apiResponse(200, {
        token: 'admin-opaque-token',
        name: 'Lucía Torres',
        username: 'lucia.torres',
        role: 'ADMINISTRATOR',
      }),
    )
    const user = userEvent.setup()
    renderApp()

    await fillSignInForm(user, 'lucia.torres', 'AdminSecure123!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByRole('heading', { name: 'Administración' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Lucía Torres')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('lucia.torres')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Administrador')

    const stored = JSON.parse(sessionStorage.getItem(STAFF_SESSION_KEY) || '{}')
    expect(stored.token).toBe('admin-opaque-token')
    expect(stored.username).toBe('lucia.torres')
    expect(stored.role).toBe('ADMINISTRATOR')
  })

  it('inicia sesión como Recepcionista y muestra la pantalla Recepción', async () => {
    fetchMock.mockResolvedValueOnce(
      apiResponse(200, {
        token: 'recep-opaque-token',
        name: 'Elena Ruiz',
        username: 'elena.ruiz',
        role: 'RECEPTIONIST',
      }),
    )
    const user = userEvent.setup()
    renderApp()

    await fillSignInForm(user, 'elena.ruiz', 'RecepSecure123!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByRole('heading', { name: 'Recepción' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Elena Ruiz')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('elena.ruiz')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Recepcionista')
  })

  it('inicia sesión como Oftalmólogo y muestra la pantalla Especialista', async () => {
    fetchMock.mockResolvedValueOnce(
      apiResponse(200, {
        token: 'ophth-opaque-token',
        name: 'Diego León',
        username: 'diego.leon',
        role: 'OPHTHALMOLOGIST',
      }),
    )
    const user = userEvent.setup()
    renderApp()

    await fillSignInForm(user, 'diego.leon', 'OphthSecure123!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByRole('heading', { name: 'Especialista' })).toBeInTheDocument()
    expect(screen.getByText('Sesión de personal activa.')).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Diego León')
    expect(screen.getByTestId('staff-username')).toHaveTextContent('diego.leon')
    expect(screen.getByTestId('staff-role')).toHaveTextContent('ROL · Oftalmólogo')
  })

  it('rechaza credenciales inválidas y mantiene en pantalla de login', async () => {
    fetchMock.mockResolvedValue(apiResponse(422, { code: 'INVALID_CREDENTIALS' }))
    const user = userEvent.setup()
    renderApp()

    await fillSignInForm(user, 'lucia.torres', 'WrongPassword!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(
      await screen.findByText('El usuario o la contraseña no son correctos.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(sessionStorage.getItem(STAFF_SESSION_KEY)).toBeNull()
  })

  it('rechaza cuenta inactiva y muestra mensaje de activación', async () => {
    fetchMock.mockResolvedValue(apiResponse(403, { code: 'ACCOUNT_INACTIVE' }))
    const user = userEvent.setup()
    renderApp()

    await fillSignInForm(user, 'inactive.user', 'SomePassword!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByText('Activa tu cuenta para continuar.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(sessionStorage.getItem(STAFF_SESSION_KEY)).toBeNull()
  })

  it('rechaza cuenta sin acceso a Electron / deshabilitada', async () => {
    fetchMock.mockResolvedValue(apiResponse(403, { code: 'ACCOUNT_DISABLED' }))
    const user = userEvent.setup()
    renderApp()

    await fillSignInForm(user, 'disabled.user', 'SomePassword!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(
      await screen.findByText('Esta cuenta no está habilitada para acceder al escritorio.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(sessionStorage.getItem(STAFF_SESSION_KEY)).toBeNull()
  })

  it('rechaza cuentas de paciente con mensaje de escritorio', async () => {
    fetchMock.mockResolvedValue(apiResponse(403, { code: 'ACCOUNT_TYPE_FORBIDDEN' }))
    const user = userEvent.setup()
    renderApp()

    await fillSignInForm(user, 'paciente.ana', 'PatientPassword!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(
      await screen.findByText('Esta cuenta no está habilitada para acceder al escritorio.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    expect(sessionStorage.getItem(STAFF_SESSION_KEY)).toBeNull()
  })

  it('reintenta tras fallo de conexión conservando el usuario ingresado', async () => {
    fetchMock.mockRejectedValueOnce(new Error('Connection failure'))
    fetchMock.mockResolvedValueOnce(
      apiResponse(200, {
        token: 'reconnected-token',
        name: 'Elena Ruiz',
        username: 'elena.ruiz',
        role: 'RECEPTIONIST',
      }),
    )
    const user = userEvent.setup()
    renderApp()

    await fillSignInForm(user, 'elena.ruiz', 'RecepSecure123!')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByText(CONNECTION_ERROR_MESSAGE)).toBeInTheDocument()
    expect(screen.getByLabelText('Nombre de usuario')).toHaveValue('elena.ruiz')

    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('heading', { name: 'Recepción' })).toBeInTheDocument()
    expect(screen.getByTestId('staff-name')).toHaveTextContent('Elena Ruiz')
  })
})
