import { useCallback, useEffect, useState } from 'react'
import { followOrders } from '../services/orderService'

/** A counter that grows with every change of an order, here or on another screen. */
export function useLiveOrders() {
  const [version, setVersion] = useState(0)
  const refresh = useCallback(() => setVersion((current) => current + 1), [])
  useEffect(() => followOrders(refresh), [refresh])
  return { version, refresh }
}
