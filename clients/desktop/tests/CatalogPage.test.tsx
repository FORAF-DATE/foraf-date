import '@testing-library/jest-dom/vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AppRoutes } from '../src/routes/AppRoutes'

const fetchMock = vi.fn()

const RETINA = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02'
const GLAUCOMA = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e03'
const CORNEA = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e04'
const OCT = 'a0000000-0000-4000-8000-000000000001'
const FIELD = 'a0000000-0000-4000-8000-000000000002'
const NEW_ID = 'a0000000-0000-4000-8000-000000000003'

const admin = { name: 'Lucía Torres', username: 'lucia.torres', role: 'ADMINISTRATOR' }

const specialties = [
  { id: RETINA, code: 'RETINA', name: 'Retina', description: null, active: true },
  { id: GLAUCOMA, code: 'GLAUCOMA', name: 'Glaucoma', description: null, active: true },
  { id: CORNEA, code: 'CORNEA', name: 'Córnea', description: null, active: false },
]

function service(overrides: Record<string, unknown> = {}) {
  return {
    id: OCT,
    specialtyId: RETINA,
    compatibleSpecialtyIds: [GLAUCOMA],
    code: 'OCT-MACULA',
    name: 'Tomografía macular',
    description: 'Imagen de la mácula.',
    durationMinutes: 30,
    price: 45,
    requiresPreparation: true,
    active: true,
    createdAt: '2026-12-01T10:00:00Z',
    updatedAt: '2026-12-01T10:00:00Z',
    ...overrides,
  }
}

const inactiveField = service({
  id: FIELD, code: 'CV', name: 'Campo visual', specialtyId: GLAUCOMA, compatibleSpecialtyIds: [],
  description: null, price: 20.5, durationMinutes: 20, requiresPreparation: false, active: false,
})

function apiResponse(status: number, body: unknown): Response {
  return { ok: status >= 200 && status < 300, status, json: async () => body } as Response
}

type Respond = (init: RequestInit | undefined) => Response | Promise<Response>
let routes: Array<{ method: string; suffix: string; respond: Respond }> = []
let calls: Array<{ method: string; url: string; body: unknown }> = []

/** Registers the answer to a request; routes added later take precedence, so tests can override the defaults. */
function on(method: string, suffix: string, respond: Respond | Response) {
  routes.unshift({ method, suffix, respond: typeof respond === 'function' ? respond : () => respond })
}

function installRouter() {
  fetchMock.mockImplementation(async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    const body = typeof init?.body === 'string' ? JSON.parse(init.body) : undefined
    calls.push({ method, url, body })
    const route = routes.find((candidate) => candidate.method === method && url.endsWith(candidate.suffix))
    if (!route) throw new Error(`Unexpected request: ${method} ${url}`)
    return route.respond(init)
  })
}

function catalogCalls(method?: string) {
  return calls.filter((call) => call.url.includes('/api/v1/') && (method === undefined || call.method === method))
}

function defaultApi(role = 'ADMINISTRATOR') {
  on('GET', '/staff/me', apiResponse(200, { ...admin, role }))
  on('GET', '/api/v1/services', apiResponse(200, [service(), inactiveField]))
  on('GET', '/api/v1/specialties', apiResponse(200, specialties))
  on('GET', `/api/v1/services/${OCT}/specialists`, apiResponse(200, [
    { id: 'sp1', fullName: 'Valeria Mendoza', specialtyIds: [RETINA] },
    { id: 'sp2', fullName: 'Diego León', specialtyIds: [GLAUCOMA, RETINA] },
  ]))
  on('GET', `/api/v1/services/${FIELD}/specialists`, apiResponse(200, []))
}

function renderCatalog() {
  return render(
    <MemoryRouter initialEntries={['/catalogo']}>
      <AppRoutes />
    </MemoryRouter>,
  )
}

async function openCatalog() {
  renderCatalog()
  expect(await screen.findByRole('heading', { name: 'Catálogo de servicios' })).toBeInTheDocument()
  await screen.findByText('Tomografía macular')
}

function rowOf(name: string) {
  return screen.getByRole('button', { name }).closest('tr') as HTMLElement
}

async function fillValidForm(user: ReturnType<typeof userEvent.setup>, dialog: HTMLElement) {
  await user.type(within(dialog).getByLabelText('Código'), 'ecografía-ocular')
  await user.type(within(dialog).getByLabelText('Nombre'), 'Ecografía ocular')
  await user.selectOptions(within(dialog).getByLabelText('Especialidad principal'), RETINA)
  await user.type(within(dialog).getByLabelText('Duración (minutos)'), '25')
  await user.type(within(dialog).getByLabelText('Precio (USD)'), '60,5')
}

describe('Administración del catálogo en Electron Desktop (SRVC-FE-01)', () => {
  beforeEach(() => {
    fetchMock.mockReset()
    routes = []
    calls = []
    installRouter()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  describe('acceso por rol', () => {
    it('muestra la navegación del catálogo solo al administrador', async () => {
      defaultApi()
      renderCatalog()

      const nav = await screen.findByRole('navigation', { name: 'Navegación principal' })
      expect(within(nav).getByRole('link', { name: 'Inicio' })).toBeInTheDocument()
      expect(within(nav).getByRole('link', { name: 'Catálogo de servicios' })).toHaveAttribute('href', '/catalogo')
    })

    it.each(['RECEPTIONIST', 'OPHTHALMOLOGIST'])('bloquea el catálogo al rol %s sin llamar a la API', async (role) => {
      defaultApi(role)
      renderCatalog()

      expect(await screen.findByRole('alert')).toHaveTextContent('No tienes acceso a esta sección.')
      expect(screen.getByRole('link', { name: 'Volver al inicio' })).toHaveAttribute('href', '/panel')
      const nav = screen.getByRole('navigation', { name: 'Navegación principal' })
      expect(within(nav).queryByRole('link', { name: 'Catálogo de servicios' })).not.toBeInTheDocument()
      expect(catalogCalls()).toHaveLength(0)
    })

    it('envía al inicio de sesión cuando no hay sesión', async () => {
      on('GET', '/staff/me', apiResponse(401, { code: 'SESSION_REQUIRED' }))
      renderCatalog()

      expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
      expect(catalogCalls()).toHaveLength(0)
    })

    it('usa todo el ancho de la ventana: barra lateral, barra superior con la cuenta y contenido', async () => {
      defaultApi()
      await openCatalog()

      expect(screen.getByText('Lucía Torres')).toBeInTheDocument()
      expect(screen.getByText('Administrador')).toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Cerrar sesión' })).toBeInTheDocument()
      expect(document.querySelector('.shell')).not.toBeNull()
      expect(document.querySelector('.page')).toBeNull()
    })
  })

  describe('listado', () => {
    it('muestra los servicios activos e inactivos con sus datos', async () => {
      defaultApi()
      await openCatalog()

      const active = within(rowOf('Tomografía macular'))
      expect(active.getByText('OCT-MACULA')).toBeInTheDocument()
      expect(active.getByText('Retina')).toBeInTheDocument()
      expect(active.getByText('30 min')).toBeInTheDocument()
      expect(active.getByText(/45[.,]00/)).toBeInTheDocument()
      expect(active.getByText('Activo')).toBeInTheDocument()

      const inactive = within(rowOf('Campo visual'))
      expect(inactive.getByText('Inactivo')).toBeInTheDocument()
      expect(inactive.getByText('Glaucoma')).toBeInTheDocument()
      expect(inactive.getByText(/20[.,]50/)).toBeInTheDocument()
    })

    it('muestra el estado de carga y luego la tabla', async () => {
      defaultApi()
      let release: (response: Response) => void = () => {}
      on('GET', '/api/v1/services', () => new Promise<Response>((resolve) => { release = resolve }))
      renderCatalog()

      expect(await screen.findByText('Cargando el catálogo…')).toBeInTheDocument()
      expect(screen.queryByRole('table')).not.toBeInTheDocument()

      release(apiResponse(200, [service()]))
      expect(await screen.findByRole('table', { name: 'Servicios del catálogo' })).toBeInTheDocument()
      expect(screen.queryByText('Cargando el catálogo…')).not.toBeInTheDocument()
    })

    it('muestra el estado vacío cuando el catálogo no tiene servicios', async () => {
      defaultApi()
      on('GET', '/api/v1/services', apiResponse(200, []))
      renderCatalog()

      expect(await screen.findByText('Aún no hay servicios en el catálogo.')).toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Crear el primer servicio' })).toBeInTheDocument()
    })

    it('filtra por texto sin distinguir acentos, por especialidad y por estado', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()

      await user.type(screen.getByLabelText('Buscar'), 'tomografia')
      expect(screen.getByText('Tomografía macular')).toBeInTheDocument()
      expect(screen.queryByText('Campo visual')).not.toBeInTheDocument()

      await user.clear(screen.getByLabelText('Buscar'))
      await user.selectOptions(screen.getByLabelText('Especialidad'), GLAUCOMA)
      expect(screen.queryByText('Tomografía macular')).not.toBeInTheDocument()
      expect(screen.getByText('Campo visual')).toBeInTheDocument()

      await user.selectOptions(screen.getByLabelText('Especialidad'), '')
      await user.selectOptions(screen.getByLabelText('Estado'), 'ACTIVE')
      expect(screen.getByText('Tomografía macular')).toBeInTheDocument()
      expect(screen.queryByText('Campo visual')).not.toBeInTheDocument()
    })

    it('avisa cuando ningún servicio coincide y permite limpiar los filtros', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()

      await user.type(screen.getByLabelText('Buscar'), 'zzz')
      expect(screen.getByText('Ningún servicio coincide con los filtros.')).toBeInTheDocument()

      await user.click(screen.getByRole('button', { name: 'Limpiar filtros' }))
      expect(screen.getByText('Tomografía macular')).toBeInTheDocument()
      expect(screen.getByLabelText('Buscar')).toHaveValue('')
    })
  })

  describe('errores al cargar', () => {
    it('reintenta tras un fallo de conexión', async () => {
      defaultApi()
      let attempts = 0
      on('GET', '/api/v1/services', () => {
        attempts += 1
        if (attempts === 1) throw new TypeError('Failed to fetch')
        return apiResponse(200, [service()])
      })
      const user = userEvent.setup()
      renderCatalog()

      expect(await screen.findByText('No pudimos conectar con FORAF-DATE. Revisa tu conexión e inténtalo de nuevo.')).toBeInTheDocument()
      await user.click(screen.getByRole('button', { name: 'Reintentar' }))

      expect(await screen.findByText('Tomografía macular')).toBeInTheDocument()
    })

    it('muestra el error del servicio y permite reintentar', async () => {
      defaultApi()
      on('GET', '/api/v1/specialties', apiResponse(500, { detail: 'boom' }))
      renderCatalog()

      expect(await screen.findByText('No pudimos completar la operación. Inténtalo de nuevo.')).toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument()
      expect(screen.queryByRole('table')).not.toBeInTheDocument()
    })

    it('vuelve al inicio de sesión si la sesión terminó', async () => {
      defaultApi()
      on('GET', '/api/v1/services', apiResponse(401, { detail: 'expired' }))
      renderCatalog()

      expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    })
  })

  describe('crear un servicio', () => {
    it('valida los campos antes de enviar', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
      const dialog = screen.getByRole('dialog', { name: 'Nuevo servicio' })
      await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))

      expect(within(dialog).getByText('Ingresa el código del servicio.')).toBeInTheDocument()
      expect(within(dialog).getByText('Ingresa el nombre del servicio.')).toBeInTheDocument()
      expect(within(dialog).getByText('Selecciona la especialidad principal.')).toBeInTheDocument()
      expect(within(dialog).getByText('Ingresa una duración entera mayor a 0 minutos.')).toBeInTheDocument()
      expect(within(dialog).getByText('Ingresa el precio del servicio.')).toBeInTheDocument()
      expect(within(dialog).getByLabelText('Código')).toHaveAttribute('aria-invalid', 'true')
      expect(catalogCalls('POST')).toHaveLength(0)
    })

    it('crea el servicio, lo agrega a la lista y muestra su detalle', async () => {
      defaultApi()
      on('POST', '/api/v1/services', (init) => {
        const sent = JSON.parse(String(init?.body))
        return apiResponse(201, service({ ...sent, id: NEW_ID, active: true }))
      })
      on('GET', `/api/v1/services/${NEW_ID}/specialists`, apiResponse(200, []))
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
      const dialog = screen.getByRole('dialog', { name: 'Nuevo servicio' })
      await fillValidForm(user, dialog)
      await user.click(within(dialog).getByLabelText('Glaucoma'))
      await user.click(within(dialog).getByLabelText('Requiere preparación previa del paciente'))
      await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))

      expect(await screen.findByText('Servicio creado.')).toBeInTheDocument()
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
      expect(catalogCalls('POST')[0].body).toEqual({
        specialtyId: RETINA,
        compatibleSpecialtyIds: [GLAUCOMA],
        code: 'ECOGRAFÍA-OCULAR',
        name: 'Ecografía ocular',
        description: null,
        durationMinutes: 25,
        price: 60.5,
        requiresPreparation: true,
      })
      expect(screen.getByRole('button', { name: 'Ecografía ocular' })).toBeInTheDocument()
      expect(screen.getByRole('complementary', { name: 'Detalle de Ecografía ocular' })).toBeInTheDocument()
    })

    it('mantiene todos los servicios visibles al crear varios seguidos, sin recargar', async () => {
      defaultApi()
      on('GET', '/api/v1/services', apiResponse(200, []))
      let sequence = 0
      on('POST', '/api/v1/services', (init) => {
        sequence += 1
        const id = `b0000000-0000-4000-8000-00000000000${sequence}`
        on('GET', `/api/v1/services/${id}/specialists`, apiResponse(200, []))
        return apiResponse(201, service({ ...JSON.parse(String(init?.body)), id, active: true }))
      })
      const user = userEvent.setup()
      renderCatalog()
      await user.click(await screen.findByRole('button', { name: 'Crear el primer servicio' }))

      for (const name of ['Zeta servicio', 'Alfa servicio', 'Media servicio']) {
        if (name !== 'Zeta servicio') await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
        const dialog = screen.getByRole('dialog', { name: 'Nuevo servicio' })
        await user.type(within(dialog).getByLabelText('Código'), name.slice(0, 4))
        await user.type(within(dialog).getByLabelText('Nombre'), name)
        await user.selectOptions(within(dialog).getByLabelText('Especialidad principal'), RETINA)
        await user.type(within(dialog).getByLabelText('Duración (minutos)'), '25')
        await user.type(within(dialog).getByLabelText('Precio (USD)'), '10')
        await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))
        await screen.findByText('Servicio creado.')
      }

      const table = screen.getByRole('table', { name: 'Servicios del catálogo' })
      expect(within(table).getAllByRole('button', { name: /^(Alfa|Media|Zeta) servicio$/ }).map((button) => button.textContent))
        .toEqual(['Alfa servicio', 'Media servicio', 'Zeta servicio'])
      expect(catalogCalls('GET').filter((call) => call.url.endsWith('/api/v1/services'))).toHaveLength(1)
    })

    it('ofrece solo especialidades activas y quita la principal de las compatibles', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
      const dialog = screen.getByRole('dialog', { name: 'Nuevo servicio' })
      expect(within(dialog).queryByRole('option', { name: 'Córnea' })).not.toBeInTheDocument()

      await user.selectOptions(within(dialog).getByLabelText('Especialidad principal'), GLAUCOMA)
      await user.click(within(dialog).getByLabelText('Retina'))
      expect(within(dialog).getByLabelText('Retina')).toBeChecked()

      await user.selectOptions(within(dialog).getByLabelText('Especialidad principal'), RETINA)
      expect(within(dialog).queryByLabelText('Retina')).not.toBeInTheDocument()
      expect(within(dialog).getByLabelText('Glaucoma')).not.toBeChecked()
    })

    it('muestra el código duplicado junto al campo y conserva lo escrito', async () => {
      defaultApi()
      on('POST', '/api/v1/services', apiResponse(409, { status: 409, detail: "A service with code 'ECOGRAFÍA-OCULAR' already exists" }))
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
      const dialog = screen.getByRole('dialog', { name: 'Nuevo servicio' })
      await fillValidForm(user, dialog)
      await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))

      expect(await within(dialog).findByText('Ya existe un servicio con ese código.')).toBeInTheDocument()
      expect(within(dialog).getByLabelText('Código')).toHaveAttribute('aria-invalid', 'true')
      expect(within(dialog).getByLabelText('Nombre')).toHaveValue('Ecografía ocular')
      expect(within(dialog).getByRole('button', { name: 'Guardar' })).toBeEnabled()
    })

    it('muestra el nombre duplicado, el rechazo por rol y la falla de conexión como errores del formulario', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()
      await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
      const dialog = screen.getByRole('dialog', { name: 'Nuevo servicio' })
      await fillValidForm(user, dialog)

      on('POST', '/api/v1/services', apiResponse(409, { detail: "A service with name 'Ecografía ocular' already exists" }))
      await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))
      expect(await within(dialog).findByText('Ya existe un servicio con ese nombre.')).toBeInTheDocument()

      on('POST', '/api/v1/services', apiResponse(403, { detail: 'Forbidden' }))
      await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))
      expect(await within(dialog).findByText('No tienes permiso para realizar esta acción.')).toBeInTheDocument()

      on('POST', '/api/v1/services', () => { throw new TypeError('Failed to fetch') })
      await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))
      expect(await within(dialog).findByText('No pudimos conectar con FORAF-DATE. Revisa tu conexión e inténtalo de nuevo.'))
        .toBeInTheDocument()
      expect(within(dialog).getByLabelText('Nombre')).toHaveValue('Ecografía ocular')
    })

    it('muestra el 400 del servidor y se cierra con Cancelar o Escape', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()
      await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
      const dialog = screen.getByRole('dialog', { name: 'Nuevo servicio' })
      await fillValidForm(user, dialog)

      on('POST', '/api/v1/services', apiResponse(400, { detail: 'Request is malformed or contains an invalid value' }))
      await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))
      expect(await within(dialog).findByText('Revisa los datos e inténtalo de nuevo.')).toBeInTheDocument()

      await user.click(within(dialog).getByRole('button', { name: 'Cancelar' }))
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

      await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
      expect(screen.getByRole('dialog', { name: 'Nuevo servicio' })).toBeInTheDocument()
      await user.keyboard('{Escape}')
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    })

    it('vuelve al inicio de sesión si la sesión terminó al guardar', async () => {
      defaultApi()
      on('POST', '/api/v1/services', apiResponse(401, { detail: 'expired' }))
      const user = userEvent.setup()
      await openCatalog()
      await user.click(screen.getByRole('button', { name: 'Nuevo servicio' }))
      await fillValidForm(user, screen.getByRole('dialog', { name: 'Nuevo servicio' }))
      await user.click(screen.getByRole('button', { name: 'Guardar' }))

      expect(await screen.findByRole('heading', { name: 'Acceso del personal' })).toBeInTheDocument()
    })
  })

  describe('editar un servicio', () => {
    it('rellena el formulario, reemplaza el servicio y actualiza la fila sin recargar', async () => {
      defaultApi()
      on('PUT', `/api/v1/services/${OCT}`, (init) => apiResponse(200, service({
        ...JSON.parse(String(init?.body)), updatedAt: '2026-12-02T10:00:00Z',
      })))
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Editar Tomografía macular' }))
      const dialog = screen.getByRole('dialog', { name: 'Editar servicio' })
      expect(within(dialog).getByLabelText('Código')).toHaveValue('OCT-MACULA')
      expect(within(dialog).getByLabelText('Especialidad principal')).toHaveValue(RETINA)
      expect(within(dialog).getByLabelText('Duración (minutos)')).toHaveValue('30')
      expect(within(dialog).getByLabelText('Precio (USD)')).toHaveValue('45.00')
      expect(within(dialog).getByLabelText('Glaucoma')).toBeChecked()
      expect(within(dialog).getByLabelText('Requiere preparación previa del paciente')).toBeChecked()

      await user.clear(within(dialog).getByLabelText('Duración (minutos)'))
      await user.type(within(dialog).getByLabelText('Duración (minutos)'), '40')
      await user.click(within(dialog).getByLabelText('Glaucoma'))
      await user.click(within(dialog).getByRole('button', { name: 'Guardar' }))

      expect(await screen.findByText('Servicio actualizado.')).toBeInTheDocument()
      expect(catalogCalls('PUT')[0].body).toMatchObject({ durationMinutes: 40, compatibleSpecialtyIds: [] })
      expect(within(screen.getByRole('complementary', { name: 'Detalle de Tomografía macular' })).getByText('40 min')).toBeInTheDocument()
      expect(screen.getByText('Servicio actualizado', { selector: '.detail-eyebrow' })).toBeInTheDocument()
    })

    it('informa un servicio que ya no existe', async () => {
      defaultApi()
      on('PUT', `/api/v1/services/${OCT}`, apiResponse(404, { detail: 'Service not found' }))
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Editar Tomografía macular' }))
      await user.click(screen.getByRole('button', { name: 'Guardar' }))

      expect(await screen.findByText('No encontramos el servicio. Actualiza la lista e inténtalo de nuevo.')).toBeInTheDocument()
    })
  })

  describe('activar y desactivar', () => {
    it('pide confirmación, cambia el estado y refleja el cambio de inmediato', async () => {
      defaultApi()
      on('PATCH', `/api/v1/services/${OCT}/status`, (init) => apiResponse(200, service({ active: JSON.parse(String(init?.body)).active })))
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Desactivar Tomografía macular' }))
      const dialog = screen.getByRole('dialog', { name: 'Desactivar servicio' })
      expect(dialog).toHaveTextContent('dejará de mostrarse a los pacientes')
      await user.click(within(dialog).getByRole('button', { name: 'Desactivar' }))

      expect(await screen.findByText('Servicio desactivado.')).toBeInTheDocument()
      expect(catalogCalls('PATCH')[0].body).toEqual({ active: false })
      expect(within(rowOf('Tomografía macular')).getByText('Inactivo')).toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Activar Tomografía macular' })).toBeInTheDocument()
    })

    it('activa un servicio inactivo', async () => {
      defaultApi()
      on('PATCH', `/api/v1/services/${FIELD}/status`, apiResponse(200, { ...inactiveField, active: true }))
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Activar Campo visual' }))
      await user.click(within(screen.getByRole('dialog', { name: 'Activar servicio' })).getByRole('button', { name: 'Activar' }))

      expect(await screen.findByText('Servicio activado.')).toBeInTheDocument()
      expect(catalogCalls('PATCH')[0].body).toEqual({ active: true })
      expect(within(rowOf('Campo visual')).getByText('Activo')).toBeInTheDocument()
    })

    it('no envía nada al cancelar', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Desactivar Tomografía macular' }))
      await user.click(screen.getByRole('button', { name: 'Cancelar' }))

      expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
      expect(catalogCalls('PATCH')).toHaveLength(0)
      expect(within(rowOf('Tomografía macular')).getByText('Activo')).toBeInTheDocument()
    })

    it('mantiene el diálogo y el estado cuando el servidor rechaza el cambio', async () => {
      defaultApi()
      on('PATCH', `/api/v1/services/${OCT}/status`, apiResponse(403, { detail: 'Forbidden' }))
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Desactivar Tomografía macular' }))
      const dialog = screen.getByRole('dialog', { name: 'Desactivar servicio' })
      await user.click(within(dialog).getByRole('button', { name: 'Desactivar' }))

      expect(await within(dialog).findByText('No tienes permiso para realizar esta acción.')).toBeInTheDocument()
      expect(within(rowOf('Tomografía macular')).getByText('Activo')).toBeInTheDocument()
      expect(within(dialog).getByRole('button', { name: 'Desactivar' })).toBeEnabled()
    })
  })

  describe('detalle y especialistas compatibles', () => {
    it('pliega las columnas que el detalle ya muestra mientras está abierto y las devuelve al cerrarlo', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()
      const table = () => screen.getByRole('table', { name: 'Servicios del catálogo' })
      expect(within(table()).getByRole('columnheader', { name: 'Duración' })).toBeInTheDocument()

      await user.click(screen.getByRole('button', { name: 'Tomografía macular' }))
      const panel = await screen.findByRole('complementary', { name: 'Detalle de Tomografía macular' })
      expect(within(table()).queryByRole('columnheader', { name: 'Duración' })).not.toBeInTheDocument()
      expect(within(table()).queryByRole('columnheader', { name: 'Código' })).not.toBeInTheDocument()
      expect(within(rowOf('Tomografía macular')).getByText(/OCT-MACULA · Retina/)).toBeInTheDocument()
      expect(within(panel).getByText('Servicio seleccionado')).toBeInTheDocument()
      expect(within(panel).getByText('30 min')).toBeInTheDocument()

      await user.click(within(panel).getByRole('button', { name: 'Cerrar detalle' }))
      expect(within(table()).getByRole('columnheader', { name: 'Duración' })).toBeInTheDocument()
      expect(within(rowOf('Tomografía macular')).getByText('30 min')).toBeInTheDocument()
    })

    it('muestra el detalle con las especialidades y los especialistas compatibles', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Tomografía macular' }))

      const panel = await screen.findByRole('complementary', { name: 'Detalle de Tomografía macular' })
      expect(within(panel).getByText('Imagen de la mácula.')).toBeInTheDocument()
      expect(within(panel).getAllByText('Retina').length).toBeGreaterThan(0)
      expect(within(panel).getByText('Glaucoma')).toBeInTheDocument()
      expect(within(panel).getByText('Sí')).toBeInTheDocument()
      expect(await within(panel).findByText('Valeria Mendoza')).toBeInTheDocument()
      expect(within(panel).getByText('Diego León')).toBeInTheDocument()
      expect(within(panel).getByText('Glaucoma, Retina')).toBeInTheDocument()
    })

    it('avisa cuando ningún especialista puede realizar el servicio', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Campo visual' }))

      expect(await screen.findByText('Ningún especialista activo puede realizar este servicio.')).toBeInTheDocument()
      expect(screen.getByText('Sin descripción.')).toBeInTheDocument()
    })

    it('explica que el directorio no está disponible y reintenta', async () => {
      defaultApi()
      let attempts = 0
      on('GET', `/api/v1/services/${OCT}/specialists`, () => {
        attempts += 1
        return attempts === 1
          ? apiResponse(503, { detail: 'The specialist directory is unavailable; try again later' })
          : apiResponse(200, [{ id: 'sp1', fullName: 'Valeria Mendoza', specialtyIds: [RETINA] }])
      })
      const user = userEvent.setup()
      await openCatalog()

      await user.click(screen.getByRole('button', { name: 'Tomografía macular' }))
      const panel = await screen.findByRole('complementary', { name: 'Detalle de Tomografía macular' })
      expect(await within(panel).findByText(/directorio de especialistas no está disponible/)).toBeInTheDocument()

      await user.click(within(panel).getByRole('button', { name: 'Reintentar' }))
      expect(await within(panel).findByText('Valeria Mendoza')).toBeInTheDocument()
    })

    it('abre la edición y el cambio de estado desde el detalle y se cierra', async () => {
      defaultApi()
      const user = userEvent.setup()
      await openCatalog()
      await user.click(screen.getByRole('button', { name: 'Tomografía macular' }))
      const panel = await screen.findByRole('complementary', { name: 'Detalle de Tomografía macular' })

      await user.click(within(panel).getByRole('button', { name: 'Editar' }))
      expect(screen.getByRole('dialog', { name: 'Editar servicio' })).toBeInTheDocument()
      await user.click(screen.getByRole('button', { name: 'Cancelar' }))

      await user.click(within(panel).getByRole('button', { name: 'Desactivar' }))
      expect(screen.getByRole('dialog', { name: 'Desactivar servicio' })).toBeInTheDocument()
      await user.click(screen.getByRole('button', { name: 'Cancelar' }))

      await user.click(within(panel).getByRole('button', { name: 'Cerrar detalle' }))
      await waitFor(() => expect(screen.queryByRole('complementary', { name: 'Detalle de Tomografía macular' })).not.toBeInTheDocument())
    })

    it('vuelve a leer los especialistas compatibles después de editar el servicio', async () => {
      defaultApi()
      let reads = 0
      on('GET', `/api/v1/services/${OCT}/specialists`, () => {
        reads += 1
        return apiResponse(200, [])
      })
      on('PUT', `/api/v1/services/${OCT}`, (init) => apiResponse(200, service({
        ...JSON.parse(String(init?.body)), updatedAt: '2026-12-02T10:00:00Z',
      })))
      const user = userEvent.setup()
      await openCatalog()
      await user.click(screen.getByRole('button', { name: 'Tomografía macular' }))
      await screen.findByText('Ningún especialista activo puede realizar este servicio.')
      expect(reads).toBe(1)

      await user.click(screen.getByRole('button', { name: 'Editar Tomografía macular' }))
      await user.click(screen.getByRole('button', { name: 'Guardar' }))
      await screen.findByText('Servicio actualizado.')

      await waitFor(() => expect(reads).toBe(2))
    })
  })
})
