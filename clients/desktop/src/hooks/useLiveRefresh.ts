import { useEffect, useRef } from 'react'

/** Runs `refresh` every time `version` grows, to read again what was asked for by hand. */
export function useLiveRefresh(version: number, refresh: () => Promise<void>) {
  const latest = useRef(refresh)
  latest.current = refresh
  useEffect(() => {
    // A failed refresh keeps what is shown; the next action reports the problem.
    if (version > 0) void latest.current().catch(() => undefined)
  }, [version])
}
