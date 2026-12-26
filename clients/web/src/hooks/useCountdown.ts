import { useEffect, useState } from 'react'

const secondsUntil = (instant: string) => Math.max(0, Math.ceil((Date.parse(instant) - Date.now()) / 1000))

/** Whole seconds left until `instant`, or `null` without one. */
export function useCountdown(instant: string | null): number | null {
  const [, setTick] = useState(0)

  useEffect(() => {
    if (instant === null) return undefined
    const timer = window.setInterval(() => setTick((value) => value + 1), 1000)
    return () => window.clearInterval(timer)
  }, [instant])

  return instant === null ? null : secondsUntil(instant)
}
