import { useEffect, useRef, useState } from 'react'
import { ApiConnectionError, ApiRequestError } from '../utils/apiErrors'
import { getPatientProfile } from '../services/patientProfileService'
import type { PatientProfile } from '../types/patientProfile'

export type ProfileStatus = 'loading' | 'present' | 'missing' | 'error'

/** Looks up the patient profile and exposes it with the lookup status; `reload` repeats the lookup. */
export function usePatientProfile(onSessionLost: () => void) {
  const [status, setStatus] = useState<ProfileStatus>('loading')
  const [profile, setProfile] = useState<PatientProfile | null>(null)
  const [attempt, setAttempt] = useState(0)
  const [lookupError, setLookupError] = useState('')
  // Navigating changes the callback, and that must not repeat the lookup.
  const onSessionLostRef = useRef(onSessionLost)
  onSessionLostRef.current = onSessionLost

  useEffect(() => {
    let active = true
    setStatus('loading')
    setProfile(null)
    getPatientProfile().then((current) => {
      if (active) {
        setProfile(current)
        setStatus(current ? 'present' : 'missing')
      }
    }).catch((error: unknown) => {
      if (!active) return
      if (error instanceof ApiRequestError && error.code === 'UNAUTHENTICATED') {
        onSessionLostRef.current()
        return
      }
      setLookupError(error instanceof ApiConnectionError ? error.message : 'No pudimos consultar tu perfil.')
      setStatus('error')
    })
    return () => { active = false }
  }, [attempt])

  function saved(next: PatientProfile) {
    setProfile(next)
    setStatus('present')
  }

  return { status, profile, lookupError, reload: () => setAttempt((value) => value + 1), saved, updated: setProfile }
}
