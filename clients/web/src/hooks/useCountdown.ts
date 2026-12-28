import { useEffect, useState } from 'react'
import type { Hold } from '../types/booking'

/**
 * The monotonic clock ignores changes of the device time but can stop while the device sleeps, so the longest of both
 * elapsed times is taken.
 */
function secondsLeft({ secondsToConfirm, requestedAt }: Hold): number {
  const elapsed = Math.max(performance.now() - requestedAt.monotonic, Date.now() - requestedAt.wall)
  return Math.max(0, Math.ceil(secondsToConfirm - elapsed / 1000))
}

/** Whole seconds left to confirm the hold. */
export function useCountdown(hold: Hold): number {
  const [, setTick] = useState(0)

  useEffect(() => {
    const timer = window.setInterval(() => setTick((value) => value + 1), 1000)
    return () => window.clearInterval(timer)
  }, [])

  return secondsLeft(hold)
}
