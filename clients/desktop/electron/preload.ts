import { contextBridge, ipcRenderer } from 'electron'
// Only types: a sandboxed preload cannot load other files.
import type { AgendaStreamMessage, StaffBridges } from '../shared/bridge'

const staffSession: StaffBridges['staffSession'] = {
  request: (operation, body) => ipcRenderer.invoke('staff-session', operation, body),
}

const staffApi: StaffBridges['staffApi'] = {
  request: (request) => ipcRenderer.invoke('staff-api', request),
}

const staffFiles: StaffBridges['staffFiles'] = {
  open: (orderId, fileId) => ipcRenderer.invoke('staff-order-file', orderId, fileId),
}

let streamCount = 0

const staffStream: StaffBridges['staffStream'] = {
  open: (target, listener) => {
    const streamId = `agenda-${Date.now()}-${++streamCount}`
    const relay = (_event: unknown, id: string, message: AgendaStreamMessage) => {
      if (id === streamId) listener(message)
    }
    ipcRenderer.on('staff-stream', relay)
    ipcRenderer.invoke('staff-stream-open', streamId, target).catch(() => listener({ type: 'closed' }))
    return () => {
      ipcRenderer.removeListener('staff-stream', relay)
      void ipcRenderer.invoke('staff-stream-close', streamId)
    }
  },
}

contextBridge.exposeInMainWorld('staffSession', staffSession)
contextBridge.exposeInMainWorld('staffApi', staffApi)
contextBridge.exposeInMainWorld('staffFiles', staffFiles)
contextBridge.exposeInMainWorld('staffStream', staffStream)
