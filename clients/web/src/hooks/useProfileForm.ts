import type { FormEvent } from 'react'
import type { PatientProfile } from '../types/patientProfile'
import { formFieldsFor, type Field } from '../utils/profileForm'
import { prepareSubmission } from '../utils/profileSubmission'
import { useProfileDraft } from './useProfileDraft'
import { useProfileSave, type ProfileSaveHandlers } from './useProfileSave'
import type { ProfileStatus } from './usePatientProfile'

interface ProfileFormOptions extends ProfileSaveHandlers {
  status: ProfileStatus
  profile: PatientProfile | null
}

function focusField(form: HTMLFormElement, field: Field) {
  (form.elements.namedItem(field) as HTMLInputElement | null)?.focus()
}

/** Coordinates the profile form: what is typed, what has to be done with it and saving it. */
export function useProfileForm(options: ProfileFormOptions) {
  const { status, profile, onOpenChange } = options
  const isEditing = status === 'present'
  const { setErrors, load, ...draft } = useProfileDraft()
  const { save, clearError, reset, ...outcome } = useProfileSave(options)

  // Filled before the form is shown, so it never renders without the saved values.
  function open() {
    load(profile)
    reset()
    onOpenChange(true)
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (outcome.saving) return
    const form = event.currentTarget
    const submission = prepareSubmission(draft.draft, draft.emailProvider, profile, isEditing)

    setErrors(submission.kind === 'invalid' ? submission.errors : {})
    clearError()
    if (submission.kind === 'invalid') {
      focusField(form, submission.field)
      return
    }
    if (submission.kind === 'unchanged') {
      onOpenChange(false)
      return
    }

    const rejected = await save({ ...submission, isEditing, formFields: formFieldsFor(isEditing) })
    if (rejected) {
      setErrors({ [rejected.name]: rejected.message })
      focusField(form, rejected.name)
    }
  }

  return { ...draft, ...outcome, open, submit }
}
