import { ipcMain, shell } from 'electron'
import { pathToFileURL } from 'node:url'
import { API_TIMEOUT_MS, apiBase, devUrl } from './apiBase'
import { isAllowedApiRequest } from './apiRoutes'
import { BOARD_STREAM, ORDERS_STREAM, PRICE_STREAM, RECORDS_STREAM, SESSION_STREAM } from '../shared/bridge'
import { isSpecialistId } from './streamReader'
import { agendaStreams, openAgendaStream } from './streams'
import { getMainWindow, rendererFile } from './window'

const routes = { login: 'staff/login', me: 'staff/me', logout: 'logout' }

/** Only the app's own main frame, loaded from the renderer bundle or dev server, may use the session. */
function isTrustedSender(event: Electron.IpcMainInvokeEvent): boolean {
  const rendererUrl = new URL(devUrl || pathToFileURL(rendererFile).href)
  const senderUrl = event.senderFrame ? new URL(event.senderFrame.url) : null
  return event.sender === getMainWindow()?.webContents && event.senderFrame === event.sender.mainFrame
    && senderUrl !== null && senderUrl.origin === rendererUrl.origin && senderUrl.pathname === rendererUrl.pathname
}

export function registerIpcHandlers() {
  ipcMain.handle('staff-session', async (event, operation: unknown, credentials?: unknown) => {
    if (!isTrustedSender(event) || typeof operation !== 'string' || !Object.hasOwn(routes, operation)) {
      throw new Error('Unsupported staff session request')
    }
    const base = await apiBase('auth')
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
        ...(request.idempotencyKey ? { 'Idempotency-Key': request.idempotencyKey } : {}),
      },
      ...(hasBody ? { body: JSON.stringify(request.body) } : {}),
    })
    return { status: response.status, body: await response.text() }
  })
  ipcMain.handle('staff-order-file', async (event, orderId: unknown, fileId: unknown) => {
    const request = { service: 'orders', method: 'GET', path: `orders/${String(orderId)}/files/${String(fileId)}` }
    if (!isTrustedSender(event) || !isAllowedApiRequest(request)) {
      throw new Error('Unsupported staff file request')
    }
    const response = await event.sender.session.fetch(new URL(request.path, await apiBase('orders')).toString(), {
      credentials: 'include', redirect: 'error', signal: AbortSignal.timeout(API_TIMEOUT_MS),
    })
    if (!response.ok) return { status: response.status, body: await response.text() }
    const url = new URL(((await response.json()) as { url: string }).url)
    if (url.protocol !== 'https:' && !(url.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(url.hostname))) {
      throw new Error('The file link requires HTTPS outside local development')
    }
    await shell.openExternal(url.toString())
    return { status: 204, body: '' }
  })
  ipcMain.handle('staff-stream-open', (event, streamId: unknown, target: unknown) => {
    if (!isTrustedSender(event) || typeof streamId !== 'string'
        || (target !== null && target !== PRICE_STREAM && target !== SESSION_STREAM && target !== BOARD_STREAM && target !== RECORDS_STREAM && target !== ORDERS_STREAM
            && !isSpecialistId(target))) {
      throw new Error('Unsupported staff stream request')
    }
    void openAgendaStream(event.sender, streamId, target)
  })
  ipcMain.handle('staff-stream-close', (event, streamId: unknown) => {
    if (!isTrustedSender(event) || typeof streamId !== 'string') return
    agendaStreams.get(streamId)?.abort()
    agendaStreams.delete(streamId)
  })
}
