import { useEffect, useState } from 'react'
import { BOARD_STREAM } from '../../shared/bridge'
import { followAgenda } from '../services/liveUpdates'

/** A counter that grows with every change of the day board, and whether the live connection is lost. */
export function useLiveBoard() {
  const [version, setVersion] = useState(0)
  const [lost, setLost] = useState(false)
  useEffect(() => followAgenda(BOARD_STREAM, () => setVersion((current) => current + 1), true,
    (connected) => setLost(!connected)), [])
  return { version, lost }
}
