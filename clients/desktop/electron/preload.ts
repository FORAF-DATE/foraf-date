import { contextBridge, ipcRenderer } from 'electron'

contextBridge.exposeInMainWorld('staffSession', {
  request: (operation: 'login' | 'me' | 'logout', body?: { username: string; password: string }) =>
    ipcRenderer.invoke('staff-session', operation, body),
})

contextBridge.exposeInMainWorld('staffApi', {
  request: (request: unknown) => ipcRenderer.invoke('staff-api', request),
})

let streamCount = 0

contextBridge.exposeInMainWorld('staffStream', {
  open: (specialistId: string | null, listener: (message: unknown) => void) => {
    const streamId = `agenda-${Date.now()}-${++streamCount}`
    const relay = (_event: unknown, id: string, message: unknown) => {
      if (id === streamId) listener(message)
    }
    ipcRenderer.on('staff-stream', relay)
    ipcRenderer.invoke('staff-stream-open', streamId, specialistId).catch(() => listener({ type: 'closed' }))
    return () => {
      ipcRenderer.removeListener('staff-stream', relay)
      void ipcRenderer.invoke('staff-stream-close', streamId)
    }
  },
})
