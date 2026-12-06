import { app, BrowserWindow, ipcMain } from 'electron'
import * as path from 'path'
import { readFile } from 'node:fs/promises'
import { pathToFileURL } from 'node:url'

let mainWindow: BrowserWindow | null = null
const rendererFile = path.join(__dirname, '../dist/index.html')
const devUrl = process.env.VITE_DEV_SERVER_URL || process.env.ELECTRON_START_URL
const routes = { login: 'staff/login', me: 'staff/me', logout: 'logout' }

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

if (process.env.NODE_ENV !== 'test') {
  app.whenReady().then(() => {
    ipcMain.handle('staff-session', async (event, operation: unknown, credentials?: unknown) => {
      const rendererUrl = new URL(devUrl || pathToFileURL(rendererFile).href)
      const senderUrl = event.senderFrame ? new URL(event.senderFrame.url) : null
      if (event.sender !== mainWindow?.webContents || event.senderFrame !== event.sender.mainFrame
        || !senderUrl || senderUrl.origin !== rendererUrl.origin || senderUrl.pathname !== rendererUrl.pathname
        || typeof operation !== 'string' || !Object.hasOwn(routes, operation)) {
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
