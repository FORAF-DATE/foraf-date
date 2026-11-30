import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CONNECTION_ERROR_MESSAGE } from '../src/services/authApi'
import { TOKEN_KEY } from '../src/services/session'
import { AppRoutes } from '../src/routes/AppRoutes'

const fetchMock = vi.fn()
const profileFetchMock = vi.fn()
const savedProfile = {
  fullName: 'Ana Vera',
  identificationNumber: '0100000017',
  birthDate: '1996-08-12',
  mobileNumber: '0991234567',
  contactEmail: null,
  address: null,
}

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
    fetchMock.mockReset()
    profileFetchMock.mockReset()
    profileFetchMock.mockResolvedValue(apiResponse(200, savedProfile))
    vi.stubGlobal('fetch', (url: string, options?: RequestInit) =>
      (url.startsWith('/api/patients') ? profileFetchMock : fetchMock)(url, options))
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

  it('muestra solo el saludo hasta abrir la sección de datos', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    renderApp()

    const welcome = await screen.findByRole('heading', { name: 'Bienvenido/a' })
    expect(welcome).toBeInTheDocument()
    expect(welcome.closest('.card')).toHaveClass('card-full-page')
    expect(screen.getByText('ana.vera')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Inicio' })).toHaveAttribute('aria-current', 'page')
    expect(screen.queryByText('PERFIL DE PACIENTE')).not.toBeInTheDocument()
    expect(profileFetchMock).not.toHaveBeenCalled()
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/auth/patients/me',
      expect.objectContaining({ headers: { Authorization: 'Bearer opaque-token' } }),
    )
  })

  it('abre el formulario desde el menú lateral y descarta cambios al cancelar', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    const user = userEvent.setup()
    renderApp()

    await screen.findByRole('button', { name: 'Mis datos' })
    await user.click(screen.getByRole('button', { name: 'Mis datos' }))
    await user.click(await screen.findByRole('button', { name: 'Completar mis datos' }))
    expect(screen.getByRole('dialog', { name: 'Completa tu perfil' })).toBeInTheDocument()
    await user.type(screen.getByLabelText(/Nombre completo/), 'Ana Vera')
    await user.click(screen.getByRole('button', { name: 'Cancelar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Completar mis datos' }))
    expect(screen.getByLabelText(/Nombre completo/)).toHaveValue('')
  })

  it('oculta la barra al guardar el perfil', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(201, { fullName: 'Ana Vera', welcomeStatus: 'PENDING' }))
    const user = userEvent.setup()
    renderApp()
    await screen.findByRole('button', { name: 'Mis datos' })
    await user.click(screen.getByRole('button', { name: 'Mis datos' }))
    await user.click(await screen.findByRole('button', { name: 'Completar mis datos' }))
    await user.click(screen.getByRole('button', { name: 'Guardar mi perfil' }))
    expect(screen.getByText('Ingresa tu nombre completo.')).toBeInTheDocument()
    expect(screen.getByText('Ingresa tu correo de contacto.')).toBeInTheDocument()
    expect(profileFetchMock).toHaveBeenCalledTimes(1)
    await fillProfile(user)
    await user.click(screen.getByRole('button', { name: 'Guardar mi perfil' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Perfil completado correctamente.')
    expect(screen.queryByRole('button', { name: 'Completar mis datos' })).not.toBeInTheDocument()
    expect(profileFetchMock).toHaveBeenLastCalledWith('/api/patients', expect.objectContaining({
      method: 'POST',
      headers: { Authorization: 'Bearer opaque-token', 'Content-Type': 'application/json' },
      body: JSON.stringify({ fullName: 'Ana Vera', identificationNumber: '0100000017',
        birthDate: '1996-08-12', mobileNumber: '0991234567', contactEmail: 'ana@gmail.com' }),
    }))
  })

  it('muestra el error de cédula y conserva el formulario al reintentar una desconexión', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(409, { code: 'ID_ALREADY_USED', field: 'identificationNumber' }))
    profileFetchMock.mockRejectedValueOnce(new Error('offline'))
    profileFetchMock.mockResolvedValueOnce(apiResponse(201, { fullName: 'Ana Vera', welcomeStatus: 'PENDING' }))
    const user = userEvent.setup()
    renderApp()
    await screen.findByRole('button', { name: 'Mis datos' })
    await user.click(screen.getByRole('button', { name: 'Mis datos' }))
    await user.click(await screen.findByRole('button', { name: 'Completar mis datos' }))
    await fillProfile(user)
    await user.click(screen.getByRole('button', { name: 'Guardar mi perfil' }))
    expect(await screen.findByText('Esta cédula ya está registrada.')).toBeInTheDocument()
    const documentNumber = screen.getByLabelText(/Cédula/)
    await user.clear(documentNumber)
    await user.type(documentNumber, '0100000025')
    await user.click(screen.getByRole('button', { name: 'Guardar mi perfil' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(CONNECTION_ERROR_MESSAGE)
    expect(documentNumber).toHaveValue('0100000025')
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Perfil completado correctamente')
  })

  it('ofrece reintentar una consulta fallida sin tratarla como perfil ausente', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(503, { code: 'SERVICE_UNAVAILABLE' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    const user = userEvent.setup()
    renderApp()
    await user.click(await screen.findByRole('button', { name: 'Mis datos' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(CONNECTION_ERROR_MESSAGE)
    expect(screen.queryByRole('button', { name: 'Completar mis datos' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('button', { name: 'Completar mis datos' })).toBeInTheDocument()
  })

  it('permite editar datos de contacto y mantiene visibles los datos de identidad', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(200, savedProfile))
    profileFetchMock.mockResolvedValueOnce(apiResponse(200, {
      ...savedProfile,
      mobileNumber: '0981234567',
      contactEmail: 'ana@gmail.com',
    }))
    const user = userEvent.setup()
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Mis datos' }))
    await user.click(await screen.findByRole('button', { name: 'Editar mis datos' }))
    await user.clear(screen.getByLabelText(/Celular/))
    await user.type(screen.getByLabelText(/Celular/), '0981234567')
    await user.type(screen.getByLabelText(/Correo de contacto/), 'ana@example.com')
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(screen.getByText('Ingresa un correo de Gmail válido (@gmail.com).')).toBeInTheDocument()

    await user.clear(screen.getByLabelText(/Correo de contacto/))
    await user.type(screen.getByLabelText(/Correo de contacto/), 'ana@gmail.com')
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Tus datos se actualizaron correctamente.')
    expect(screen.getByText('0100000017')).toBeInTheDocument()
    expect(screen.getByText('0981234567')).toBeInTheDocument()
    expect(profileFetchMock).toHaveBeenLastCalledWith('/api/patients/me', expect.objectContaining({
      method: 'PATCH',
      headers: { Authorization: 'Bearer opaque-token', 'Content-Type': 'application/json' },
      body: JSON.stringify({
        mobileNumber: '0981234567',
        contactEmail: 'ana@gmail.com',
        address: null,
      }),
    }))
  })

  it('cierra sesión, revoca el token y vuelve al sign-in', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockResolvedValueOnce(apiResponse(204, undefined))
    const user = userEvent.setup()
    renderApp()

    await screen.findByRole('heading', { name: 'Bienvenido/a' })
    await user.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' }, { timeout: 5000 })).toBeInTheDocument()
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

    await screen.findByRole('heading', { name: 'Bienvenido/a' })
    await user.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    expect(
      await screen.findByText('No pudimos cerrar la sesión. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Bienvenido/a' })).toBeInTheDocument()
    expect(sessionStorage.getItem(TOKEN_KEY)).toBe('opaque-token')
  })

  it('conserva la sesión si falla la conexión al cerrar', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'opaque-token')
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockRejectedValueOnce(new Error('network down'))
    const user = userEvent.setup()
    renderApp()

    await screen.findByRole('heading', { name: 'Bienvenido/a' })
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

    expect(await screen.findByRole('heading', { name: 'Bienvenido/a' })).toBeInTheDocument()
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

async function fillProfile(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText(/Nombre completo/), 'Ana Vera')
  await user.type(screen.getByLabelText(/Cédula/), '0100000017')
  await user.type(screen.getByLabelText(/Fecha de nacimiento/), '12/08/1996')
  await user.type(screen.getByLabelText(/Celular/), '0991234567')
  await user.type(screen.getByLabelText(/Correo de contacto/), 'ana@gmail.com')
}
