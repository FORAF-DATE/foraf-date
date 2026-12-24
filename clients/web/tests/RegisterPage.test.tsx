import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AppRouter from '../src/routes/AppRouter'

const fetchMock = vi.fn()

function apiResponse(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
  } as Response
}

function renderApp(path = '/registro') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AppRouter />
    </MemoryRouter>,
  )
}

async function fillRegistrationForm(
  user: ReturnType<typeof userEvent.setup>,
  confirmation = 'Example password 42',
) {
  await user.type(screen.getByLabelText('Nombre de usuario'), 'ana.vera')
  await user.type(screen.getByLabelText('Contraseña'), 'Example password 42')
  await user.type(screen.getByLabelText('Confirmar contraseña'), confirmation)
}

describe('Registro de pacientes', () => {
  beforeEach(() => {
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('muestra los textos, ayudas y placeholders de la guía visual', () => {
    renderApp()

    expect(screen.getByText('FORAF-DATE')).toBeInTheDocument()
    const heading = screen.getByRole('heading', { name: 'Crea tus credenciales' })
    expect(heading).toBeInTheDocument()
    expect(heading.closest('.card')).toHaveClass('card-full-page')
    expect(screen.getByText('Configura el acceso a FORAF-DATE.')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('Ej. ana.vera')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('Ingresa tu contraseña')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('Repite tu contraseña')).toBeInTheDocument()
    expect(screen.getByText('Usa entre 4 y 30 caracteres.')).toBeInTheDocument()
    expect(screen.getByText('15 a 128 caracteres. Se permiten espacios.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Crear cuenta' })).toBeInTheDocument()
    expect(screen.getByText('¿Ya tienes cuenta? Iniciar sesión')).toBeInTheDocument()
  })

  it('crea la cuenta y muestra el aviso', async () => {
    fetchMock.mockResolvedValue(apiResponse(201, { username: 'ana.vera' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillRegistrationForm(user)
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }))

    expect(await screen.findByText('Cuenta creada')).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/auth/patients/registration',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({
          username: 'ana.vera',
          password: 'Example password 42',
          passwordConfirmation: 'Example password 42',
        }),
      }),
    )
  })

  it('muestra el estado de envío y evita envíos duplicados', async () => {
    let resolveFetch!: (value: Response) => void
    fetchMock.mockImplementation(
      () =>
        new Promise<Response>((resolve) => {
          resolveFetch = resolve
        }),
    )

    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillRegistrationForm(user)
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }))

    const submittingButton = screen.getByRole('button', { name: 'Creando cuenta...' })
    expect(submittingButton).toBeDisabled()

    resolveFetch(apiResponse(201, { username: 'ana.vera' }))
    expect(await screen.findByText('Cuenta creada')).toBeInTheDocument()
  })

  it('muestra errores de los campos vacíos sin llamar a la API', async () => {
    const user = userEvent.setup({ delay: null })
    renderApp()

    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }))

    expect(await screen.findByText('Ingresa tu usuario.')).toBeInTheDocument()
    expect(screen.getByText('Ingresa tu contraseña.')).toBeInTheDocument()
    expect(screen.getByText('Repite tu contraseña.')).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('valida la longitud de usuario y contraseña antes de llamar a la API', async () => {
    const user = userEvent.setup({ delay: null })
    renderApp()

    await user.type(screen.getByLabelText('Nombre de usuario'), 'ana')
    await user.type(screen.getByLabelText('Contraseña'), 'corta')
    await user.type(screen.getByLabelText('Confirmar contraseña'), 'corta')
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }))

    expect(await screen.findByText('Usa entre 4 y 30 caracteres.')).toBeInTheDocument()
    expect(screen.getByText('Usa entre 15 y 128 caracteres.')).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('rechaza contraseñas distintas antes de llamar a la API', async () => {
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillRegistrationForm(user, 'Otra contraseña 42')
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }))

    expect(await screen.findByText('Las contraseñas no coinciden.')).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('muestra el error de usuario duplicado del backend', async () => {
    fetchMock.mockResolvedValue(apiResponse(409, { code: 'USERNAME_TAKEN', field: 'username' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillRegistrationForm(user)
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }))

    expect(
      await screen.findByText('Ese usuario ya está en uso. Elige otro.'),
    ).toBeInTheDocument()
  })

  it('reintenta tras un fallo de conexión sin perder el usuario', async () => {
    fetchMock.mockRejectedValueOnce(new Error('network down'))
    fetchMock.mockResolvedValueOnce(apiResponse(201, { username: 'ana.vera' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await fillRegistrationForm(user)
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }))

    expect(
      await screen.findByText(
        'No pudimos conectar con FORAF-DATE. Revisa tu conexión e inténtalo de nuevo.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByLabelText('Nombre de usuario')).toHaveValue('ana.vera')

    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByText('Cuenta creada')).toBeInTheDocument()
  })

  it('abre el login como pantalla inicial', async () => {
    fetchMock.mockResolvedValue(apiResponse(401, { code: 'SESSION_REQUIRED' }))
    renderApp('/')

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
  })

  it('conecta el registro con el login y la vista privada', async () => {
    fetchMock
      .mockResolvedValueOnce(apiResponse(201, { username: 'ana.vera' }))
      .mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
      .mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
      .mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    const user = userEvent.setup({ delay: null })
    renderApp('/registro')

    await fillRegistrationForm(user)
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }))

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()

    await user.type(screen.getByLabelText('Nombre de usuario'), 'ana.vera')
    await user.type(screen.getByLabelText('Contraseña'), 'Example password 42')
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    // The loading screen has the same title: wait for the account.
    expect(await screen.findByText('ana.vera')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Bienvenido/a' })).toBeInTheDocument()
  })
})
