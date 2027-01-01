import { afterEach, expect, it, vi } from 'vitest'
import { NOTICE_WINDOW_MS, watch } from '../src/services/liveNotices'

class FakeStream extends EventTarget {
  static last: FakeStream
  constructor() {
    super()
    FakeStream.last = this
  }
  close() {}
}

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

it('answers a burst of notices once', () => {
  vi.useFakeTimers()
  vi.stubGlobal('EventSource', FakeStream)
  const onChange = vi.fn()
  const stop = watch('/stream', 'changed', onChange)

  for (let notice = 0; notice < 50; notice++) FakeStream.last.dispatchEvent(new Event('changed'))
  vi.advanceTimersByTime(NOTICE_WINDOW_MS)

  expect(onChange).toHaveBeenCalledTimes(1)
  stop()
})
