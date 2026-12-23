import type { PatientProfile } from '../types/patientProfile'
import type { Draft } from './profileForm'

/** The body that registers the profile of a patient who has none yet. */
export function creationRequest(clean: Draft, birthDate: string) {
  return {
    fullName: clean.fullName,
    identificationNumber: clean.identificationNumber,
    birthDate,
    mobileNumber: clean.mobileNumber,
    contactEmail: clean.contactEmail,
    address: clean.address || undefined,
  }
}

/** The profile as the screen shows it once the creation was accepted. */
export function profileFromDraft(clean: Draft, birthDate: string): PatientProfile {
  return {
    fullName: clean.fullName,
    identificationNumber: clean.identificationNumber,
    birthDate,
    mobileNumber: clean.mobileNumber,
    contactEmail: clean.contactEmail,
    address: clean.address || null,
  }
}
