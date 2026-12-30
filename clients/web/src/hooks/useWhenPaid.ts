import { useEffect, useRef } from 'react'

/** Calls `onPaid` once, when the payment is confirmed. */
export function useWhenPaid(paid: boolean, onPaid: () => void) {
  const done = useRef(false)

  useEffect(() => {
    if (!paid || done.current) return
    done.current = true
    onPaid()
  }, [paid, onPaid])
}
