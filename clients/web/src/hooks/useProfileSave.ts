import { useEffect, useState } from 'react'
import { createPatientProfile, updatePatientProfile } from '../services/patientProfileService'
import type { PatientProfile } from '../types/patientProfile'
import type { changesFrom, Draft, ProfileFieldDefinition } from '../utils/profileForm'
import { creationRequest, profileFromDraft } from '../utils/profileRequest'
import { interpretSaveError } from '../utils/profileSaveError'

export interface ProfileSaveHandlers {
  onOpenChange: (open: boolean) => void
  onSessionLost: () => void
  onReload: () => void
  onCreated: (profile: PatientProfile) => void
  onUpdated: (profile: PatientProfile) => void
}

interface SaveRequest {
  isEditing: boolean
  clean: Draft
  birthDate: string
  changes: ReturnType<typeof changesFrom>
  formFields: readonly ProfileFieldDefinition[]
}

/** Sends the profile to the server and keeps the outcome of the last save. */
export function useProfileSave(open: boolean, profile: PatientProfile | null, handlers: ProfileSaveHandlers) {
  const [saveError, setSaveError] = useState('')
  const [connectionFailed, setConnectionFailed] = useState(false)
  const [saving, setSaving] = useState(false)
  const [confirmation, setConfirmation] = useState('')

  useEffect(() => {
    if (!open) return
    setSaveError('')
    // The confirmation belongs to the last save: opening the form again clears it.
    setConfirmation('')
  }, [open, profile])

  function clearError() {
    setSaveError('')
    setConnectionFailed(false)
  }

  /** Returns the field the server rejected, so the form can point at it. */
  async function save({ isEditing, clean, birthDate, changes, formFields }: SaveRequest) {
    setSaving(true)
    try {
      if (isEditing) {
        handlers.onUpdated(await updatePatientProfile(changes))
        setConfirmation('Tus datos se actualizaron correctamente.')
      } else {
        await createPatientProfile(creationRequest(clean, birthDate))
        handlers.onCreated(profileFromDraft(clean, birthDate))
        setConfirmation('Perfil completado correctamente.')
      }
      handlers.onOpenChange(false)
    } catch (error) {
      const failure = interpretSaveError(error, formFields)
      if (failure.kind === 'session-lost') {
        handlers.onSessionLost()
      } else if (failure.kind === 'profile-exists') {
        handlers.onReload()
        handlers.onOpenChange(false)
      } else if (failure.kind === 'field') {
        return { name: failure.field.name, message: failure.message }
      } else {
        setConnectionFailed(failure.connectionFailed)
        setSaveError(failure.message)
      }
    } finally {
      setSaving(false)
    }
    return null
  }

  return { saveError, connectionFailed, saving, confirmation, clearError, save }
}
