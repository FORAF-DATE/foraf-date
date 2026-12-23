import { useState } from 'react'
import type { PatientProfile } from '../types/patientProfile'
import { fromBirthDate, maskBirthDate } from '../utils/birthDate'
import {
  draftFromProfile,
  emailProviders,
  emptyDraft,
  splitSupportedEmail,
  type Draft,
  type Field,
  type FieldErrors,
} from '../utils/profileForm'

/** What the patient is typing in the profile form, with the errors shown beside each field. */
export function useProfileDraft() {
  const [draft, setDraft] = useState<Draft>(emptyDraft)
  const [emailProvider, setEmailProvider] = useState(emailProviders[0])
  const [errors, setErrors] = useState<FieldErrors>({})

  /** Starts the form over with the saved profile, or empty when there is none. */
  function load(profile: PatientProfile | null) {
    const next = draftFromProfile(profile)
    setEmailProvider(next.emailProvider)
    setDraft(next.draft)
    setErrors({})
  }

  function edit(field: Field, value: string) {
    setDraft((current) => ({ ...current, [field]: value }))
    setErrors((current) => ({ ...current, [field]: undefined }))
  }

  // A pasted address of a supported provider keeps only its local part and selects the provider.
  function changeField(field: Field, value: string) {
    const pasted = field === 'contactEmail' ? splitSupportedEmail(value) : null
    if (pasted) setEmailProvider(pasted.provider)
    edit(field, pasted ? pasted.local : field === 'birthDate' ? maskBirthDate(value) : value)
  }

  function pickBirthDate(isoDate: string) {
    edit('birthDate', fromBirthDate(isoDate))
  }

  function changeProvider(provider: string) {
    setDraft((current) => ({ ...current, contactEmail: current.contactEmail.trim().split('@')[0] }))
    setEmailProvider(provider)
    setErrors((current) => ({ ...current, contactEmail: undefined }))
  }

  return { draft, emailProvider, errors, setErrors, load, changeField, pickBirthDate, changeProvider }
}
