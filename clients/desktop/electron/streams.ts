import { BOARD_STREAM, PRICE_STREAM, RECORDS_STREAM, SESSION_STREAM, type AgendaStreamMessage } from '../shared/bridge'
import { readAgendaStream } from './streamReader'
import { apiBase } from './apiBase'

/** Open agenda streams by the id the renderer gave them. */
export const agendaStreams = new Map<string, AbortController>()

export function closeAgendaStreams() {
  agendaStreams.forEach((controller) => controller.abort())
  agendaStreams.clear()
}

/** `target` is the price, session, board or records stream, a specialist id, or null to follow the agenda of every specialist. */
export async function openAgendaStream(sender: Electron.WebContents, streamId: string, target: string | null) {
  const controller = new AbortController()
  agendaStreams.set(streamId, controller)
  const send = (message: AgendaStreamMessage) => {
    // A stream the renderer closed stays silent.
    if (agendaStreams.get(streamId) === controller && !sender.isDestroyed()) sender.send('staff-stream', streamId, message)
  }
  try {
    const price = target === PRICE_STREAM
    const session = target === SESSION_STREAM
    const board = target === BOARD_STREAM
    const records = target === RECORDS_STREAM
    let url: URL
    if (session) url = new URL('staff/session/stream', await apiBase('auth'))
    else if (board) url = new URL('stream', await apiBase('appointments'))
    else if (records) url = new URL('stream', await apiBase('records'))
    else url = new URL(price ? 'catalog/price/stream' : 'specialists/availability-stream', await apiBase(price ? 'catalog' : 'medp'))
    if (target !== null && !price && !session && !board && !records) url.searchParams.set('specialistId', target)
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
