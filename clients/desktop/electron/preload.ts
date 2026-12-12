import { contextBridge, ipcRenderer } from 'electron'

contextBridge.exposeInMainWorld('staffSession', {
  request: (operation: 'login' | 'me' | 'logout', body?: { username: string; password: string }) =>
    ipcRenderer.invoke('staff-session', operation, body),
})

contextBridge.exposeInMainWorld('staffApi', {
  request: (request: unknown) => ipcRenderer.invoke('staff-api', request),
})
