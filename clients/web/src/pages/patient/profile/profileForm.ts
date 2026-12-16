import type { PatientProfile, UpdatePatientProfile } from '../../../services/patientProfileApi'
import { fromBirthDate } from '../../../utils/birthDate'

export const fields = [
  { name: 'fullName', label: 'Nombre completo', required: true, requiredMessage: 'Ingresa tu nombre completo.', invalid: 'Ingresa un nombre válido.', inputMode: 'text' },
  { name: 'identificationNumber', label: 'Cédula', required: true, requiredMessage: 'Ingresa tu cédula.', invalid: 'Ingresa una cédula ecuatoriana válida.', inputMode: 'numeric' },
  { name: 'birthDate', label: 'Fecha de nacimiento', required: true, requiredMessage: 'Ingresa tu fecha de nacimiento.', invalid: 'Ingresa una fecha válida hasta hoy en formato DD/MM/AAAA.', inputMode: 'text', placeholder: 'DD/MM/AAAA' },
  { name: 'mobileNumber', label: 'Celular / WhatsApp', required: true, requiredMessage: 'Ingresa tu número de celular.', invalid: 'Ingresa un celular ecuatoriano con formato 09XXXXXXXX o +5939XXXXXXXX.', inputMode: 'tel', placeholder: '09XXXXXXXX o +5939XXXXXXXX' },
  { name: 'contactEmail', label: 'Correo de contacto', required: true, requiredMessage: 'Ingresa tu correo de contacto.', invalid: 'Ingresa un correo válido de Gmail, Hotmail u Outlook.', inputMode: 'email' },
  { name: 'address', label: 'Dirección domiciliaria', requiredMessage: 'Ingresa tu dirección.', invalid: 'Revisa la dirección.', inputMode: 'text' },
] as const

export type ProfileFieldDefinition = (typeof fields)[number]
export type Field = ProfileFieldDefinition['name']
export type Draft = Record<Field, string>
export type FieldErrors = Partial<Record<Field, string>>

export const emptyDraft: Draft = { fullName: '', identificationNumber: '', birthDate: '', mobileNumber: '', contactEmail: '', address: '' }
export const editableFields = fields.filter(({ name }) => ['mobileNumber', 'contactEmail', 'address'].includes(name))
export const emailProviders = ['gmail.com', 'hotmail.com', 'outlook.com']
export const emailSyntax = /^[a-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\.[a-z0-9!#$%&'*+/=?^_`{|}~-]+)*@(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/

/** A complete address of a supported provider (a pasted one) as its local part and provider; otherwise null. */
export function splitSupportedEmail(value: string): { local: string; provider: string } | null {
  const email = value.trim().toLowerCase()
  if (!emailSyntax.test(email)) return null
  const [local, provider] = email.split('@')
  return emailProviders.includes(provider) ? { local, provider } : null
}

/** The fields shown in the form: all of them to create a profile, only the contact ones to edit it. */
export function formFieldsFor(isEditing: boolean): readonly ProfileFieldDefinition[] {
  return isEditing ? editableFields : fields
}

/** The form draft of a saved profile (or an empty one) and the provider of its email. */
export function draftFromProfile(profile: PatientProfile | null): { draft: Draft; emailProvider: string } {
  const email = profile?.contactEmail?.trim() ?? ''
  const domain = email.slice(email.lastIndexOf('@') + 1).toLowerCase()
  const provider = emailProviders.includes(domain) ? domain : ''
  return {
    emailProvider: provider || emailProviders[0],
    draft: profile ? {
      fullName: profile.fullName,
      identificationNumber: profile.identificationNumber,
      birthDate: fromBirthDate(profile.birthDate),
      mobileNumber: profile.mobileNumber,
      contactEmail: provider ? email.slice(0, email.lastIndexOf('@')) : email,
      address: profile.address ?? '',
    } : emptyDraft,
  }
}

/** Trims the draft and joins the email with the selected provider when only the local part was typed. */
export function cleanDraft(draft: Draft, emailProvider: string): Draft {
  const email = draft.contactEmail.trim().toLowerCase()
  const localEmail = email.replace(/@$/, '')
  return {
    fullName: draft.fullName.trim(),
    identificationNumber: draft.identificationNumber.trim(),
    birthDate: draft.birthDate.trim(),
    mobileNumber: draft.mobileNumber.trim(),
    contactEmail: emailProvider && localEmail && !localEmail.includes('@') ? `${localEmail}@${emailProvider}` : email,
    address: draft.address.trim(),
  }
}

/** The contact fields that differ from the saved profile. */
export function changesFrom(clean: Draft, profile: PatientProfile): UpdatePatientProfile {
  const changes: UpdatePatientProfile = {}
  const currentMobile = profile.mobileNumber
  if (clean.mobileNumber && clean.mobileNumber !== currentMobile
      && clean.mobileNumber !== `+593${currentMobile.slice(1)}`) {
    changes.mobileNumber = clean.mobileNumber
  }
  if (clean.contactEmail !== (profile.contactEmail?.trim().toLowerCase() ?? '')) {
    changes.contactEmail = clean.contactEmail || null
  }
  if (clean.address !== (profile.address?.trim() ?? '')) {
    changes.address = clean.address || null
  }
  return changes
}

/** Validation messages of the form; an edit only validates the fields that changed. */
export function validateDraft(
  clean: Draft,
  birthDate: string,
  isEditing: boolean,
  changes: UpdatePatientProfile,
): FieldErrors {
  const invalid: Partial<Record<Field, boolean>> = {
    fullName: !/^[\p{L}\p{M} '’\p{Pd}]+$/u.test(clean.fullName),
    identificationNumber: !/^\d{10}$/.test(clean.identificationNumber),
    birthDate: !birthDate,
    mobileNumber: !/^(?:0|[+]593)9[0-9]{8}$/.test(clean.mobileNumber),
    contactEmail: clean.contactEmail.indexOf('@') > 64 || !emailSyntax.test(clean.contactEmail)
      || !emailProviders.includes(clean.contactEmail.split('@')[1]),
  }
  const errors: FieldErrors = {}
  for (const field of formFieldsFor(isEditing)) {
    const required = !isEditing && 'required' in field
    if (required && !clean[field.name]) {
      errors[field.name] = field.requiredMessage
    } else if (clean[field.name] && invalid[field.name] && (!isEditing || field.name in changes)) {
      errors[field.name] = field.invalid
    }
  }
  return errors
}

/** The message of a field that the server rejected. */
export function serverFieldMessage(field: ProfileFieldDefinition, code: string): string {
  if (code === 'ID_ALREADY_USED') return 'Esta cédula ya está registrada.'
  return code === 'REQUIRED' && 'requiredMessage' in field ? field.requiredMessage : field.invalid
}
