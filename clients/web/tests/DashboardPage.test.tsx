import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CONNECTION_ERROR_MESSAGE, UNAVAILABLE_MESSAGE } from '../src/utils/apiErrors'
import AppRouter from '../src/routes/AppRouter'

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
      <AppRouter />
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

  it('redirige al sign-in si no hay sesión', async () => {
    fetchMock.mockResolvedValue(apiResponse(401, { code: 'SESSION_REQUIRED' }))
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledWith('/api/auth/patients/me', expect.objectContaining({ credentials: 'include' }))
  })

  it('muestra solo el saludo hasta abrir la sección de datos', async () => {
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    renderApp()

    // The loading screen has the same title: wait for the account.
    await screen.findByText('ana.vera')
    const welcome = screen.getByRole('heading', { name: 'Bienvenido/a' })
    expect(welcome).toBeInTheDocument()
    expect(welcome.closest('.card')).toHaveClass('card-full-page')
    expect(screen.getByRole('button', { name: 'Inicio' })).toHaveAttribute('aria-current', 'page')
    expect(screen.queryByText('PERFIL DE PACIENTE')).not.toBeInTheDocument()
    expect(profileFetchMock).not.toHaveBeenCalled()
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/auth/patients/me',
      expect.objectContaining({ credentials: 'include' }),
    )
  })

  it('abre el formulario desde el menú lateral y descarta cambios al cancelar', async () => {
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    const user = userEvent.setup({ delay: null })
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

  async function openNewProfileForm() {
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    const user = userEvent.setup({ delay: null })
    renderApp()
    await user.click(await screen.findByRole('button', { name: 'Mis datos' }))
    await user.click(await screen.findByRole('button', { name: 'Completar mis datos' }))
    return user
  }

  it('pide los datos obligatorios y solo admite correos de los proveedores soportados', async () => {
    const user = await openNewProfileForm()
    await user.click(screen.getByRole('button', { name: 'Guardar mi perfil' }))
    expect(screen.getByText('Ingresa tu nombre completo.')).toBeInTheDocument()
    expect(screen.getByText('Ingresa tu correo de contacto.')).toBeInTheDocument()
    expect(Array.from(screen.getByLabelText<HTMLSelectElement>('Dominio del correo').options, (option) => option.value))
      .toEqual(['gmail.com', 'hotmail.com', 'outlook.com'])
    await user.type(screen.getByLabelText(/Correo de contacto/), 'ana@institucion.edu.ec')
    await user.click(screen.getByRole('button', { name: 'Guardar mi perfil' }))
    expect(screen.getByText('Ingresa un correo válido de Gmail, Hotmail u Outlook.')).toBeInTheDocument()
    expect(profileFetchMock).toHaveBeenCalledTimes(1)
  })

  it.each(['gmail.com', 'hotmail.com', 'outlook.com'])('guarda el perfil con correo de %s', async (domain) => {
    const user = await openNewProfileForm()
    profileFetchMock.mockResolvedValueOnce(apiResponse(201, { fullName: 'Ana Vera', welcomeStatus: 'PENDING' }))
    await fillProfile(user, domain)
    await user.click(screen.getByRole('button', { name: 'Guardar mi perfil' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Perfil completado correctamente.')
    expect(screen.queryByRole('button', { name: 'Completar mis datos' })).not.toBeInTheDocument()
    expect(profileFetchMock).toHaveBeenLastCalledWith('/api/patients', expect.objectContaining({
      method: 'POST',
      headers: { 'x-session-request': '1', 'content-type': 'application/json' },
      body: JSON.stringify({ fullName: 'Ana Vera', identificationNumber: '0100000017',
        birthDate: '1996-08-12', mobileNumber: '0991234567', contactEmail: `ana@${domain}` }),
    }))
  })

  it('acepta el guion bajo y deja solo la parte local al pegar un correo de un proveedor soportado', async () => {
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(201, { fullName: 'Ana Vera', welcomeStatus: 'PENDING' }))
    const user = userEvent.setup({ delay: null })
    renderApp()
    await screen.findByRole('button', { name: 'Mis datos' })
    await user.click(screen.getByRole('button', { name: 'Mis datos' }))
    await user.click(await screen.findByRole('button', { name: 'Completar mis datos' }))
    await fillProfile(user)
    const email = screen.getByLabelText(/Correo de contacto/)
    await user.clear(email)
    await user.click(email)
    await user.paste('gardenia_briones2@hotmail.com')
    expect(email).toHaveValue('gardenia_briones2')
    expect(screen.getByLabelText('Dominio del correo')).toHaveValue('hotmail.com')
    await user.click(screen.getByRole('button', { name: 'Guardar mi perfil' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Perfil completado correctamente.')
    expect(profileFetchMock).toHaveBeenLastCalledWith('/api/patients', expect.objectContaining({
      body: JSON.stringify({ fullName: 'Ana Vera', identificationNumber: '0100000017',
        birthDate: '1996-08-12', mobileNumber: '0991234567', contactEmail: 'gardenia_briones2@hotmail.com' }),
    }))
  })

  it('muestra el error de cédula y conserva el formulario al reintentar una desconexión', async () => {
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(409, { code: 'ID_ALREADY_USED', field: 'identificationNumber' }))
    profileFetchMock.mockRejectedValueOnce(new Error('offline'))
    profileFetchMock.mockResolvedValueOnce(apiResponse(201, { fullName: 'Ana Vera', welcomeStatus: 'PENDING' }))
    const user = userEvent.setup({ delay: null })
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
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(503, { code: 'SERVICE_UNAVAILABLE' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(404, { code: 'PROFILE_NOT_FOUND' }))
    const user = userEvent.setup({ delay: null })
    renderApp()
    await user.click(await screen.findByRole('button', { name: 'Mis datos' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(UNAVAILABLE_MESSAGE)
    expect(screen.queryByRole('button', { name: 'Completar mis datos' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('button', { name: 'Completar mis datos' })).toBeInTheDocument()
  })

  it('permite editar datos de contacto y mantiene visibles los datos de identidad', async () => {
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(200, savedProfile))
    profileFetchMock.mockResolvedValueOnce(apiResponse(200, {
      ...savedProfile,
      mobileNumber: '0981234567',
      contactEmail: 'ana@outlook.com',
    }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Mis datos' }))
    await user.click(await screen.findByRole('button', { name: 'Editar mis datos' }))
    expect(screen.getByLabelText(/Correo de contacto/)).not.toBeRequired()
    expect(screen.getByLabelText(/Celular/)).not.toBeRequired()
    await user.type(screen.getByLabelText(/Correo de contacto/), 'descartar')
    await user.click(screen.getByRole('button', { name: 'Cancelar' }))
    expect(profileFetchMock).toHaveBeenCalledTimes(1)
    await user.click(screen.getByRole('button', { name: 'Editar mis datos' }))
    expect(screen.getByLabelText(/Correo de contacto/)).toHaveValue('')
    await user.clear(screen.getByLabelText(/Celular/))
    await user.type(screen.getByLabelText(/Celular/), '0981234567')

    await user.type(screen.getByLabelText(/Correo de contacto/), 'ana..vera@')
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(screen.getByText('Ingresa un correo válido de Gmail, Hotmail u Outlook.')).toBeInTheDocument()
    await user.clear(screen.getByLabelText(/Correo de contacto/))
    await user.type(screen.getByLabelText(/Correo de contacto/), 'ana@institucion.edu.ec')
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(screen.getByText('Ingresa un correo válido de Gmail, Hotmail u Outlook.')).toBeInTheDocument()
    expect(profileFetchMock).toHaveBeenCalledTimes(1)

    await user.clear(screen.getByLabelText(/Correo de contacto/))
    await user.type(screen.getByLabelText(/Correo de contacto/), ' ANA@ ')
    await user.selectOptions(screen.getByLabelText('Dominio del correo'), 'outlook.com')
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Tus datos se actualizaron correctamente.')
    expect(screen.getByText('0100000017')).toBeInTheDocument()
    expect(screen.getByText('0981234567')).toBeInTheDocument()
    expect(profileFetchMock).toHaveBeenLastCalledWith('/api/patients/me', expect.objectContaining({
      method: 'PATCH',
      headers: { 'x-session-request': '1', 'content-type': 'application/json' },
      body: JSON.stringify({
        mobileNumber: '0981234567',
        contactEmail: 'ana@outlook.com',
      }),
    }))
  })

  it('permite actualizar solo la dirección con el correo y el celular en blanco en el formulario', async () => {
    fetchMock.mockResolvedValue(apiResponse(200, { username: 'ana.vera' }))
    profileFetchMock.mockResolvedValueOnce(apiResponse(200, savedProfile))
    profileFetchMock.mockResolvedValueOnce(apiResponse(200, { ...savedProfile, address: 'Cuenca' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Mis datos' }))
    await user.click(await screen.findByRole('button', { name: 'Editar mis datos' }))
    await user.clear(screen.getByLabelText(/Celular/))
    await user.type(screen.getByLabelText(/Dirección domiciliaria/), 'Cuenca')
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await screen.findByText('Cuenca')).toBeInTheDocument()
    expect(profileFetchMock).toHaveBeenLastCalledWith('/api/patients/me', expect.objectContaining({
      method: 'PATCH',
      body: JSON.stringify({ address: 'Cuenca' }),
    }))
  })

  it('cierra sesión, revoca el token y vuelve al sign-in', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockResolvedValueOnce(apiResponse(204, undefined))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' }, { timeout: 5000 })).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.patient.token')).toBeNull()
    expect(fetchMock).toHaveBeenNthCalledWith(
      2,
      '/api/auth/logout',
      expect.objectContaining({
        method: 'POST',
        headers: { 'x-session-request': '1' },
      }),
    )
  })

  it('conserva la sesión si el servidor rechaza el sign-out', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockResolvedValueOnce(apiResponse(500, { code: 'INTERNAL_ERROR' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))

    expect(
      await screen.findByText('No pudimos cerrar la sesión. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Bienvenido/a' })).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.patient.token')).toBeNull()
  })

  it('conserva la sesión si falla la conexión al cerrar', async () => {
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    fetchMock.mockRejectedValueOnce(new Error('network down'))
    const user = userEvent.setup({ delay: null })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))

    expect(
      await screen.findByText('No pudimos cerrar la sesión. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.patient.token')).toBeNull()
  })

  it('permite reintentar si falla la conexión al cargar la identidad', async () => {
    fetchMock.mockRejectedValueOnce(new Error('network down'))
    fetchMock.mockResolvedValueOnce(apiResponse(200, { username: 'ana.vera' }))
    const user = userEvent.setup({ delay: null })
    renderApp()

    expect(await screen.findByText(CONNECTION_ERROR_MESSAGE)).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.patient.token')).toBeNull()

    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByText('ana.vera')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Bienvenido/a' })).toBeInTheDocument()
  })

  it('redirige con un mensaje si el token es inválido', async () => {
    fetchMock.mockResolvedValue(apiResponse(401, { code: 'SESSION_INVALID' }))
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(
      await screen.findByText('No pudimos cargar tu cuenta. Inténtalo de nuevo.'),
    ).toBeInTheDocument()
    expect(sessionStorage.getItem('foraf-date.patient.token')).toBeNull()
  })
})

async function fillProfile(user: ReturnType<typeof userEvent.setup>, domain = 'gmail.com') {
  await user.type(screen.getByLabelText(/Nombre completo/), 'Ana Vera')
  await user.type(screen.getByLabelText(/Cédula/), '0100000017')
  await user.type(screen.getByLabelText(/Fecha de nacimiento/), '12/08/1996')
  await user.type(screen.getByLabelText(/Celular/), '0991234567')
  await user.selectOptions(screen.getByLabelText('Dominio del correo'), domain)
  await user.type(screen.getByLabelText(/Correo de contacto/), ' ANA@ ')
}
