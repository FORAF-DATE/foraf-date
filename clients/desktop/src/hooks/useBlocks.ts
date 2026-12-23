import { useCallback, useEffect, useMemo, useState } from 'react'
import { listBlocks } from '../services/scheduleService'
import type { ScheduleBlock } from '../types/schedule'
import { useRemoteData } from './useRemoteData'

type BlockFilter = 'ACTIVE' | 'RELEASED' | 'ALL'

/** The temporary blocks of the agenda, with their filter and which dialog is open. */
export function useBlocks(specialistId: string, version: number, readOnly: boolean) {
  const [filter, setFilter] = useState<BlockFilter>('ACTIVE')
  const [creating, setCreating] = useState(false)
  const [releasing, setReleasing] = useState<ScheduleBlock | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  // A new `version` means the agenda changed: reload without hiding what is on screen.
  const { state, reload, update } = useRemoteData(() => listBlocks(specialistId), [specialistId], version)

  // The dialogs close if the profile is deactivated while one is open.
  useEffect(() => {
    if (readOnly) {
      setCreating(false)
      setReleasing(null)
    }
  }, [readOnly])

  const blocks = state.status === 'ready' ? state.data : []
  const visible = useMemo(() => blocks.filter((block) => filter === 'ALL' || block.status === filter), [blocks, filter])

  const upsert = useCallback((block: ScheduleBlock) => {
    update((current) => {
      const exists = current.some((candidate) => candidate.id === block.id)
      const next = exists
        ? current.map((candidate) => (candidate.id === block.id ? block : candidate))
        : [...current, block]
      return next.sort((a, b) => a.startAt.localeCompare(b.startAt))
    })
  }, [update])

  function created(block: ScheduleBlock) {
    upsert(block)
    setCreating(false)
    setFilter('ACTIVE')
    setNotice('Bloqueo creado correctamente.')
  }

  function released(block: ScheduleBlock) {
    upsert(block)
    setReleasing(null)
    setNotice('Bloqueo liberado correctamente.')
  }

  return {
    state, reload, visible, filter, setFilter, notice, creating, releasing, created, released,
    startCreating: () => { setNotice(null); setCreating(true) },
    stopCreating: () => setCreating(false),
    askRelease: setReleasing,
    stopReleasing: () => setReleasing(null),
  }
}
