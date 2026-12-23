import { useState } from 'react'
import { releaseBlock } from '../services/scheduleService'
import type { ScheduleBlock } from '../types/schedule'
import { useApiError } from './useApiError'

export function useReleaseBlock(specialistId: string, block: ScheduleBlock, onReleased: (block: ScheduleBlock) => void) {
  const describeError = useApiError()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function release() {
    setBusy(true)
    setError(null)
    try {
      onReleased(await releaseBlock(specialistId, block.id))
    } catch (failure) {
      setError(describeError(failure).message)
      setBusy(false)
    }
  }

  return { busy, error, release }
}
