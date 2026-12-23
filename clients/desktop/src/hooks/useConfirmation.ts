import { useCallback, useState } from 'react'

/**
 * The state of a confirmation dialog: which record it is about, whether the action is running and the error to show
 * inside the dialog. `describe` turns a failure into that message, or returns null when the caller handled it.
 */
export function useConfirmation<T>() {
  const [target, setTarget] = useState<T | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const open = useCallback((value: T) => {
    setError(null)
    setTarget(value)
  }, [])
  const close = useCallback(() => setTarget(null), [])

  async function run(action: (value: T) => Promise<void>, describe: (failure: unknown) => string | null) {
    if (target === null) return
    setBusy(true)
    setError(null)
    try {
      await action(target)
      setTarget(null)
    } catch (failure) {
      setError(describe(failure))
    } finally {
      setBusy(false)
    }
  }

  return { target, busy, error, open, close, run }
}
