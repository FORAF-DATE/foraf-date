import { useEffect, useState, type FormEvent } from 'react'
import { ApiConnectionError, ApiRequestError } from '../services/apiClient'
import { createPatientProfile, updatePatientProfile } from '../services/patientProfileApi'
import type { PatientProfile } from '../types/patientProfile'
import { fromBirthDate, maskBirthDate, toBirthDate } from '../utils/birthDate'
import {
  changesFrom,
  cleanDraft,
  draftFromProfile,
  emailProviders,
  emptyDraft,
  formFieldsFor,
  serverFieldMessage,
  splitSupportedEmail,
  validateDraft,
  type Draft,
  type Field,
  type FieldErrors,
} from '../utils/profileForm'
import type { ProfileStatus } from './usePatientProfile'

interface ProfileFormOptions {
  open: boolean
  status: ProfileStatus
  profile: PatientProfile | null
  onOpenChange: (open: boolean) => void
  onSessionLost: () => void
  onReload: () => void
  onCreated: (profile: PatientProfile) => void
  onUpdated: (profile: PatientProfile) => void
}

/** Draft, validation and saving of the patient profile form. */
export function useProfileForm(options: ProfileFormOptions) {
  const { open, status, profile, onOpenChange, onSessionLost, onReload, onCreated, onUpdated } = options
  const isEditing = status === 'present'
  const [draft, setDraft] = useState<Draft>(emptyDraft)
  const [emailProvider, setEmailProvider] = useState(emailProviders[0])
  const [errors, setErrors] = useState<FieldErrors>({})
  const [saveError, setSaveError] = useState('')
  const [connectionFailed, setConnectionFailed] = useState(false)
  const [saving, setSaving] = useState(false)
  const [confirmation, setConfirmation] = useState('')

  useEffect(() => {
    if (!open) return
    const next = draftFromProfile(profile)
    setEmailProvider(next.emailProvider)
    setDraft(next.draft)
    setErrors({})
    setSaveError('')
  }, [open, profile])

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

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving) return
    const form = event.currentTarget
    const formFields = formFieldsFor(isEditing)
    const clean = cleanDraft(draft, emailProvider)
    const birthDate = toBirthDate(clean.birthDate)
    const changes = profile ? changesFrom(clean, profile) : {}
    const nextErrors = validateDraft(clean, birthDate, isEditing, changes)

    setErrors(nextErrors)
    setSaveError('')
    setConnectionFailed(false)
    const firstError = formFields.find(({ name }) => nextErrors[name])
    if (firstError) {
      (form.elements.namedItem(firstError.name) as HTMLInputElement | null)?.focus()
      return
    }
    if (isEditing && Object.keys(changes).length === 0) {
      // A blank mobile number alone changes nothing; say so instead of closing the form without a word.
      if (!clean.mobileNumber) {
        const mobile = formFields.find(({ name }) => name === 'mobileNumber')
        setErrors({ mobileNumber: mobile?.requiredMessage })
        ;(form.elements.namedItem('mobileNumber') as HTMLInputElement | null)?.focus()
        return
      }
      onOpenChange(false)
      return
    }

    setSaving(true)
    try {
      if (isEditing) {
        onUpdated(await updatePatientProfile(changes))
        setConfirmation('Tus datos se actualizaron correctamente.')
      } else {
        await createPatientProfile({
          fullName: clean.fullName, identificationNumber: clean.identificationNumber, birthDate,
          mobileNumber: clean.mobileNumber, contactEmail: clean.contactEmail,
          address: clean.address || undefined,
        })
        onCreated({
          fullName: clean.fullName,
          identificationNumber: clean.identificationNumber,
          birthDate,
          mobileNumber: clean.mobileNumber,
          contactEmail: clean.contactEmail,
          address: clean.address || null,
        })
        setConfirmation('Perfil completado correctamente.')
      }
      onOpenChange(false)
    } catch (error) {
      if (error instanceof ApiRequestError && error.code === 'UNAUTHENTICATED') {
        onSessionLost()
      } else if (error instanceof ApiRequestError && error.code === 'PROFILE_EXISTS') {
        onReload()
        onOpenChange(false)
      } else if (error instanceof ApiRequestError) {
        const field = formFields.find(({ name }) => name === (error.code === 'ID_ALREADY_USED' ? 'identificationNumber' : error.field))
        if (field) {
          setErrors({ [field.name]: serverFieldMessage(field, error.code) })
          ;(form.elements.namedItem(field.name) as HTMLInputElement | null)?.focus()
        } else setSaveError('No pudimos guardar tu perfil. Revisa los datos e inténtalo de nuevo.')
      } else {
        setConnectionFailed(error instanceof ApiConnectionError)
        setSaveError(error instanceof ApiConnectionError ? error.message : 'No pudimos guardar tu perfil.')
      }
    } finally {
      setSaving(false)
    }
  }

  return {
    draft, emailProvider, errors, saveError, connectionFailed, saving, confirmation,
    changeField, pickBirthDate, changeProvider, submit,
  }
}
