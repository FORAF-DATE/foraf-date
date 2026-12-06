import { contextBridge, ipcRenderer } from 'electron'

contextBridge.exposeInMainWorld('staffSession', {
  request: (operation: 'login' | 'me' | 'logout', body?: { username: string; password: string }) =>
    ipcRenderer.invoke('staff-session', operation, body),
})
