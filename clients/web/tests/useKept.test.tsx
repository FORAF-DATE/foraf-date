import { act, renderHook } from '@testing-library/react'
import { beforeEach, describe, expect, it } from 'vitest'
import { useKept } from '../src/hooks/useKept'

describe('useKept', () => {
  beforeEach(() => window.history.replaceState(null, ''))

  it('gives back what was chosen after a reload', () => {
    const first = renderHook(() => useKept<string | null>('appointment', 'one'))
    act(() => first.result.current[1](null))
    first.unmount()

    expect(renderHook(() => useKept<string | null>('appointment', 'one')).result.current[0]).toBeNull()
  })

  it('starts clean on a new history entry', () => {
    const first = renderHook(() => useKept('from', () => 'today'))
    act(() => first.result.current[1]('tomorrow'))
    first.unmount()
    window.history.pushState(null, '')

    expect(renderHook(() => useKept('from', () => 'today')).result.current[0]).toBe('today')
  })
})
