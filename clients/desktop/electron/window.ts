import { BrowserWindow } from 'electron'
import * as path from 'path'
import { devUrl } from './apiBase'
import { closeAgendaStreams } from './streams'

export const rendererFile = path.join(__dirname, '../../dist/index.html')

let mainWindow: BrowserWindow | null = null

export function getMainWindow(): BrowserWindow | null {
  return mainWindow
}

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
