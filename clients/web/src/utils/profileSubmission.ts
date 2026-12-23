import { toBirthDate } from './birthDate'
import {
  changesFrom,
  cleanDraft,
  formFieldsFor,
  validateDraft,
  type Draft,
  type Field,
  type FieldErrors,
} from './profileForm'
import type { PatientProfile } from '../types/patientProfile'

/** What submitting the form has to do: show errors, close without saving, or save. */
type Submission =
  | { kind: 'invalid'; errors: FieldErrors; field: Field }
  | { kind: 'unchanged' }
  | { kind: 'save'; clean: Draft; birthDate: string; changes: ReturnType<typeof changesFrom> }

export function prepareSubmission(draft: Draft, emailProvider: string, profile: PatientProfile | null, isEditing: boolean): Submission {
  const formFields = formFieldsFor(isEditing)
  const clean = cleanDraft(draft, emailProvider)
  const birthDate = toBirthDate(clean.birthDate)
  const changes = profile ? changesFrom(clean, profile) : {}
  const errors = validateDraft(clean, birthDate, isEditing, changes)

  const firstError = formFields.find(({ name }) => errors[name])
  if (firstError) return { kind: 'invalid', errors, field: firstError.name }
  if (isEditing && Object.keys(changes).length === 0) {
    // A blank mobile number alone changes nothing; say so instead of closing the form without a word.
    if (!clean.mobileNumber) {
      const mobile = formFields.find(({ name }) => name === 'mobileNumber')
      return { kind: 'invalid', errors: { mobileNumber: mobile?.requiredMessage }, field: 'mobileNumber' }
    }
    return { kind: 'unchanged' }
  }
  return { kind: 'save', clean, birthDate, changes }
}
