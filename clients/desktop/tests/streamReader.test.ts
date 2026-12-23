import { afterEach, describe, expect, it, vi } from 'vitest'
import { IDLE_TIMEOUT_MS, isSpecialistId, readAgendaStream } from '../electron/streamReader'
import type { AgendaStreamMessage } from '../shared/bridge'
import { followAgenda } from '../src/services/liveUpdates'

function streamOf(...chunks: string[]): Response {
  const encoder = new TextEncoder()
  return new Response(new ReadableStream({
    start(controller) {
      chunks.forEach((chunk) => controller.enqueue(encoder.encode(chunk)))
      controller.close()
    },
  }))
}

async function read(response: Response): Promise<AgendaStreamMessage[]> {
  const messages: AgendaStreamMessage[] = []
  await readAgendaStream(response, (message) => messages.push(message), () => {})
  return messages
}

afterEach(() => {
  vi.useRealTimers()
  delete window.staffStream
})

describe('readAgendaStream', () => {
  it('reports each agenda update and ignores comments, even when an event is split across chunks', async () => {
    const messages = await read(streamOf(':connected\n\n:heartbeat\n\nevent:agenda-up', 'date\ndata:{}\n\n'))

    expect(messages).toEqual([{ type: 'open' }, { type: 'update' }, { type: 'closed' }])
  })

  it('reports the end of the session announced by MS-Auth', async () => {
    const messages = await read(streamOf(':connected\n\nevent:session-ended\ndata:{}\n\n'))

    expect(messages).toEqual([{ type: 'open' }, { type: 'update' }, { type: 'closed' }])
  })

  it('reports the status of a refused stream', async () => {
    expect(await read(new Response(null, { status: 403 }))).toEqual([{ type: 'closed', status: 403 }])
  })

  it('aborts a connection that stays silent', async () => {
    vi.useFakeTimers()
    const abort = vi.fn()
    void readAgendaStream(new Response(new ReadableStream()), () => {}, abort)

    await vi.advanceTimersByTimeAsync(IDLE_TIMEOUT_MS)

    expect(abort).toHaveBeenCalledOnce()
  })

  it('only accepts a specialist id', () => {
    expect(isSpecialistId('b0000000-0000-4000-8000-000000000009')).toBe(true)
    expect(isSpecialistId('b0000000-0000-4000-8000-000000000009&x=1')).toBe(false)
  })
})

describe('followAgenda', () => {
  function bridge() {
    const listeners: Array<(message: AgendaStreamMessage) => void> = []
    const close = vi.fn()
    window.staffStream = { open: (_id, listener) => { listeners.push(listener); return close } }
    return { listeners, close }
  }

  it('reconnects after a disconnect, catches up and stops when closed', async () => {
    vi.useFakeTimers()
    const { listeners, close } = bridge()
    const onChange = vi.fn()
    const stop = followAgenda('id', onChange)

    listeners[0]({ type: 'open' })
    listeners[0]({ type: 'update' })
    expect(onChange).toHaveBeenCalledTimes(1)

    listeners[0]({ type: 'closed' })
    await vi.advanceTimersByTimeAsync(1000)
    listeners[1]({ type: 'open' })
    expect(onChange).toHaveBeenCalledTimes(2)

    stop()
    listeners[1]({ type: 'closed' })
    await vi.advanceTimersByTimeAsync(60000)
    expect(listeners).toHaveLength(2)
    expect(close).toHaveBeenCalledTimes(2)
  })

  it.each([401, 403])('does not retry a stream refused with %i', async (status) => {
    vi.useFakeTimers()
    const { listeners } = bridge()
    const onChange = vi.fn()
    followAgenda('id', onChange)

    listeners[0]({ type: 'closed', status })
    await vi.advanceTimersByTimeAsync(60000)

    expect(listeners).toHaveLength(1)
    expect(onChange).toHaveBeenCalledOnce()
  })
})
