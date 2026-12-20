import { app, BrowserWindow, ipcMain, Menu } from 'electron'
import * as path from 'path'
import { readFile } from 'node:fs/promises'
import { pathToFileURL } from 'node:url'
import { isAllowedApiRequest } from './apiRoutes'
import { PRICE_STREAM, SESSION_STREAM, isSpecialistId, readAgendaStream, type AgendaStreamMessage } from './agendaStream'

let mainWindow: BrowserWindow | null = null
const rendererFile = path.join(__dirname, '../dist/index.html')
const devUrl = process.env.VITE_DEV_SERVER_URL || process.env.ELECTRON_START_URL
const routes = { login: 'staff/login', me: 'staff/me', logout: 'logout' }
const API_TIMEOUT_MS = 15000

/** Where each microservice lives: the path under the dev server, and the file the build writes with its base URL. */
const API_TARGETS = {
  auth: { devPath: '/api/auth/', configFile: 'auth-api.json' },
  catalog: { devPath: '/api/v1/', configFile: 'catalog-api.json' },
  medp: { devPath: '/api/v1/medical-professionals/', configFile: 'medp-api.json' },
} as const

/** The default Electron menu is in English; this one keeps the same shortcuts with Spanish labels. */
const applicationMenu: Electron.MenuItemConstructorOptions[] = [
  { label: 'Archivo', submenu: [{ role: 'quit', label: 'Salir' }] },
  {
    label: 'Editar',
    submenu: [
      { role: 'undo', label: 'Deshacer' },
      { role: 'redo', label: 'Rehacer' },
      { type: 'separator' },
      { role: 'cut', label: 'Cortar' },
      { role: 'copy', label: 'Copiar' },
      { role: 'paste', label: 'Pegar' },
      { role: 'selectAll', label: 'Seleccionar todo' },
    ],
  },
  {
    label: 'Ver',
    submenu: [
      { role: 'reload', label: 'Recargar' },
      { type: 'separator' },
      { role: 'resetZoom', label: 'Tamaño real' },
      { role: 'zoomIn', label: 'Acercar' },
      { role: 'zoomOut', label: 'Alejar' },
      { type: 'separator' },
      { role: 'togglefullscreen', label: 'Pantalla completa' },
    ],
  },
  {
    label: 'Ventana',
    submenu: [{ role: 'minimize', label: 'Minimizar' }, { role: 'close', label: 'Cerrar' }],
  },
]

export function createWindow(): BrowserWindow {
  mainWindow = new BrowserWindow({
    width: 1024,
    height: 768,
    minWidth: 800,
    minHeight: 600,
    show: false,
    title: 'FORAF-DATE - Portal de Personal',
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      preload: path.join(__dirname, 'preload.js'),
    },
  })

  mainWindow.once('ready-to-show', () => {
    mainWindow?.maximize()
    mainWindow?.show()
  })

  mainWindow.webContents.setWindowOpenHandler(() => ({ action: 'deny' }))
  mainWindow.webContents.on('will-navigate', (event) => event.preventDefault())
  if (devUrl) {
    mainWindow.loadURL(devUrl)
  } else {
    mainWindow.loadFile(rendererFile)
  }

  // A reload drops the renderer's listeners, so its streams would stay open for nobody.
  mainWindow.webContents.on('did-navigate', closeAgendaStreams)

  mainWindow.on('closed', () => {
    closeAgendaStreams()
    mainWindow = null
  })

  return mainWindow
}

/** Base URL of a microservice: the dev server proxy, or the address written by the build. */
async function apiBase(service: keyof typeof API_TARGETS): Promise<URL> {
  const target = API_TARGETS[service]
  const base = devUrl
    ? new URL(target.devPath, devUrl)
    : new URL(JSON.parse(await readFile(path.join(__dirname, '../dist', target.configFile), 'utf8')).replace(/\/+$/, '') + '/')
  if (base.protocol !== 'https:' && !(base.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(base.hostname))) {
    throw new Error('The staff API requires HTTPS outside local development')
  }
  return base
}

/** Open agenda streams by the id the renderer gave them. */
const agendaStreams = new Map<string, AbortController>()

function closeAgendaStreams() {
  agendaStreams.forEach((controller) => controller.abort())
  agendaStreams.clear()
}

/** `target` is the price or session stream, a specialist id, or null to follow the agenda of every specialist. */
async function openAgendaStream(sender: Electron.WebContents, streamId: string, target: string | null) {
  const controller = new AbortController()
  agendaStreams.set(streamId, controller)
  const send = (message: AgendaStreamMessage) => {
    // A stream the renderer closed stays silent.
    if (agendaStreams.get(streamId) === controller && !sender.isDestroyed()) sender.send('staff-stream', streamId, message)
  }
  try {
    const price = target === PRICE_STREAM
    const session = target === SESSION_STREAM
    const url = session
      ? new URL('staff/session/stream', await apiBase('auth'))
      : new URL(price ? 'catalog/price/stream' : 'specialists/availability-stream', await apiBase(price ? 'catalog' : 'medp'))
    if (target !== null && !price && !session) url.searchParams.set('specialistId', target)
    const response = await sender.session.fetch(url.toString(), {
      credentials: 'include',
      redirect: 'error',
      signal: controller.signal,
      headers: { Accept: 'text/event-stream' },
    })
    await readAgendaStream(response, send, () => controller.abort())
  } catch {
    send({ type: 'closed' })
  }
}

/** Only the app's own main frame, loaded from the renderer bundle or dev server, may use the session. */
function isTrustedSender(event: Electron.IpcMainInvokeEvent): boolean {
  const rendererUrl = new URL(devUrl || pathToFileURL(rendererFile).href)
  const senderUrl = event.senderFrame ? new URL(event.senderFrame.url) : null
  return event.sender === mainWindow?.webContents && event.senderFrame === event.sender.mainFrame
    && senderUrl !== null && senderUrl.origin === rendererUrl.origin && senderUrl.pathname === rendererUrl.pathname
}

if (process.env.NODE_ENV !== 'test') {
  app.whenReady().then(() => {
    ipcMain.handle('staff-session', async (event, operation: unknown, credentials?: unknown) => {
      if (!isTrustedSender(event) || typeof operation !== 'string' || !Object.hasOwn(routes, operation)) {
        throw new Error('Unsupported staff session request')
      }
      const base = devUrl
        ? new URL('/api/auth/', devUrl)
        : new URL(JSON.parse(await readFile(path.join(__dirname, '../dist/auth-api.json'), 'utf8')).replace(/\/+$/, '') + '/')
      if (base.protocol !== 'https:' && !(base.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(base.hostname))) {
        throw new Error('The staff API requires HTTPS outside local development')
      }
      const response = await event.sender.session.fetch(new URL(routes[operation as keyof typeof routes], base).toString(), {
        method: operation === 'me' ? 'GET' : 'POST',
        credentials: 'include',
        redirect: 'error',
        headers: {
          ...(operation === 'me' ? {} : { 'X-Session-Request': '1' }),
          ...(operation === 'login' ? { 'Content-Type': 'application/json' } : {}),
        },
        ...(operation === 'login' ? { body: JSON.stringify(credentials) } : {}),
      })
      if (operation !== 'me' && (response.ok || response.status === 401)) {
        await event.sender.session.cookies.flushStore()
      }
      return { status: response.status, body: await response.text() }
    })
    ipcMain.handle('staff-api', async (event, request: unknown) => {
      if (!isTrustedSender(event) || !isAllowedApiRequest(request)) {
        throw new Error('Unsupported staff API request')
      }
      const base = await apiBase(request.service)
      const hasBody = request.body !== undefined && request.method !== 'GET'
      const response = await event.sender.session.fetch(new URL(request.path, base).toString(), {
        method: request.method,
        credentials: 'include',
        redirect: 'error',
        signal: AbortSignal.timeout(API_TIMEOUT_MS),
        headers: {
          Accept: 'application/json',
          ...(request.method === 'GET' ? {} : { 'X-Session-Request': '1' }),
          ...(hasBody ? { 'Content-Type': 'application/json' } : {}),
        },
        ...(hasBody ? { body: JSON.stringify(request.body) } : {}),
      })
      return { status: response.status, body: await response.text() }
    })
    ipcMain.handle('staff-stream-open', (event, streamId: unknown, target: unknown) => {
      if (!isTrustedSender(event) || typeof streamId !== 'string'
          || (target !== null && target !== PRICE_STREAM && target !== SESSION_STREAM && !isSpecialistId(target))) {
        throw new Error('Unsupported staff stream request')
      }
      void openAgendaStream(event.sender, streamId, target)
    })
    ipcMain.handle('staff-stream-close', (event, streamId: unknown) => {
      if (!isTrustedSender(event) || typeof streamId !== 'string') return
      agendaStreams.get(streamId)?.abort()
      agendaStreams.delete(streamId)
    })
    Menu.setApplicationMenu(Menu.buildFromTemplate(applicationMenu))
    createWindow()

    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) {
        createWindow()
      }
    })
  })

  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') {
      app.quit()
    }
  })
}
