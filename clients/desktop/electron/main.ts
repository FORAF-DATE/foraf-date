import { app, BrowserWindow } from 'electron'
import { registerIpcHandlers } from './ipc'
import { setApplicationMenu } from './menu'
import { createWindow } from './window'

if (process.env.NODE_ENV !== 'test') {
  // Native date fields follow the language of the application: day/month/year.
  app.commandLine.appendSwitch('lang', 'es-EC')
  app.whenReady().then(() => {
    registerIpcHandlers()
    setApplicationMenu()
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
