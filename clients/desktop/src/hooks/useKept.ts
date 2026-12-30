import { useCallback, useState } from 'react'

type Kept = Record<string, unknown>

const kept = (): Kept => (window.history.state as { kept?: Kept } | null)?.kept ?? {}

/**
 * State that survives reloading the screen. It lives in the tab's history entry, so opening the screen again from the
 * menu starts clean. Never for passwords, cards or what is typed in a form.
 */
export function useKept<T>(key: string, initial: T | (() => T)): [T, (next: T) => void] {
  const [value, setValue] = useState<T>(() => {
    const all = kept()
    if (key in all) return all[key] as T
    return initial instanceof Function ? initial() : initial
  })

  const keep = useCallback((next: T) => {
    window.history.replaceState({ ...window.history.state, kept: { ...kept(), [key]: next } }, '')
    setValue(() => next)
  }, [key])

  return [value, keep]
}
