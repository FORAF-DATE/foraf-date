import { useEffect } from 'react'
import { getStandardPrice } from '../services/catalogService'
import { followPrice } from '../services/liveUpdates'
import { useApiError } from './useApiError'
import { useRemoteData } from './useRemoteData'

/** The standard price, kept up to date with changes made elsewhere. */
export function useStandardPrice() {
  const describeError = useApiError()
  const { state, reload, update } = useRemoteData(getStandardPrice)

  // Administration and reception share the price: a change made elsewhere is shown without touching what is typed.
  useEffect(() => {
    let active = true
    const stop = followPrice(() => {
      getStandardPrice()
        .then((price) => {
          // An answer older than what is shown (a save finished meanwhile) is ignored.
          if (active) update((current) => (Date.parse(price.updatedAt) < Date.parse(current.updatedAt) ? current : price))
        })
        .catch((error: unknown) => { if (active) describeError(error) })
    })
    return () => {
      active = false
      stop()
    }
  }, [describeError, update])

  return { state, reload, update }
}
