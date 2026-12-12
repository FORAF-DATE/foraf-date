import { app, BrowserWindow, ipcMain } from 'electron'
import * as path from 'path'
import { readFile } from 'node:fs/promises'
import { pathToFileURL } from 'node:url'
import { isAllowedApiRequest } from './apiRoutes'

let mainWindow: BrowserWindow | null = null
const rendererFile = path.join(__dirname, '../dist/index.html')
const devUrl = process.env.VITE_DEV_SERVER_URL || process.env.ELECTRON_START_URL
const routes = { login: 'staff/login', me: 'staff/me', logout: 'logout' }
const API_TIMEOUT_MS = 15000

/** Where each microservice lives: the path under the dev server, and the file the build writes with its base URL. */
const API_TARGETS = {
  catalog: { devPath: '/api/v1/', configFile: 'catalog-api.json' },
  medp: { devPath: '/api/v1/medical-professionals/', configFile: 'medp-api.json' },
} as const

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

  mainWindow.on('closed', () => {
    mainWindow = null
  })

  return mainWindow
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
      const target = API_TARGETS[request.service]
      const base = devUrl
        ? new URL(target.devPath, devUrl)
        : new URL(JSON.parse(await readFile(path.join(__dirname, '../dist', target.configFile), 'utf8')).replace(/\/+$/, '') + '/')
      if (base.protocol !== 'https:' && !(base.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(base.hostname))) {
        throw new Error('The staff API requires HTTPS outside local development')
      }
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
