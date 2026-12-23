import { fold } from './formatters'
import type { ListFilters } from './listFilters'
import type { OfferedService, Specialist, SpecialistInput } from '../types/specialist'

export const NAME_MAX_LENGTH = 150
export const LICENSE_MAX_LENGTH = 50

export interface SpecialistFormValues {
  fullName: string
  professionalLicenseNumber: string
  specialtyIds: string[]
  serviceIds: string[]
}

export type SpecialistFormErrors = Partial<Record<keyof SpecialistFormValues, string>>

export function emptySpecialistForm(): SpecialistFormValues {
  return { fullName: '', professionalLicenseNumber: '', specialtyIds: [], serviceIds: [] }
}

export function formFromSpecialist(specialist: Specialist): SpecialistFormValues {
  return {
    fullName: specialist.fullName,
    professionalLicenseNumber: specialist.professionalLicenseNumber,
    specialtyIds: specialist.specialties.map((specialty) => specialty.id),
    serviceIds: specialist.services.map((service) => service.id),
  }
}

/** Spanish messages for the fields the service validates, so the form never sends a request it knows is wrong. */
export function validateSpecialistForm(values: SpecialistFormValues): SpecialistFormErrors {
  const errors: SpecialistFormErrors = {}
  const name = values.fullName.trim()
  const license = values.professionalLicenseNumber.trim()
  if (name === '') errors.fullName = 'Ingresa tu nombre completo.'
  else if (name.length > NAME_MAX_LENGTH) errors.fullName = `El nombre no puede superar ${NAME_MAX_LENGTH} caracteres.`
  if (license === '') errors.professionalLicenseNumber = 'Ingresa tu número de licencia profesional.'
  else if (license.length > LICENSE_MAX_LENGTH) {
    errors.professionalLicenseNumber = `El número de licencia no puede superar ${LICENSE_MAX_LENGTH} caracteres.`
  }
  if (values.specialtyIds.length === 0) errors.specialtyIds = 'Elige al menos una especialidad.'
  return errors
}

/**
 * The form does not collect the contact email, so an edit sends back the one already stored. Only the selected services
 * that the checked specialties offer are sent; while that list is unknown the stored selection is left as it is.
 */
export function toSpecialistInput(
  values: SpecialistFormValues,
  contactEmail: string | null = null,
  offered: OfferedService[] | null = null,
): SpecialistInput {
  return {
    fullName: values.fullName.trim(),
    professionalLicenseNumber: values.professionalLicenseNumber.trim(),
    contactEmail,
    specialtyIds: values.specialtyIds,
    ...(offered && { serviceIds: values.serviceIds.filter((id) => offered.some((service) => service.id === id)) }),
  }
}

/** Search by name or license number ignoring accents and case, plus the specialty and status filters. */
export function filterSpecialists(specialists: Specialist[], filters: ListFilters): Specialist[] {
  const query = fold(filters.query.trim())
  return specialists.filter((specialist) =>
    (query === '' || fold(specialist.fullName).includes(query) || fold(specialist.professionalLicenseNumber).includes(query))
    && (filters.specialtyId === '' || specialist.specialties.some((specialty) => specialty.id === filters.specialtyId))
    && (filters.status === 'ALL' || specialist.status === filters.status))
}

/** Without a selection the specialist attends every service of their specialties. */
export function describeServices(specialist: Specialist) {
  if (specialist.services.length === 0) return 'Todos'
  const names = specialist.services.flatMap((service) => service.name ?? [])
  return names.length > 0 ? names.join(', ') : 'No disponibles'
}

export const describeSpecialties = (specialist: Specialist) => specialist.specialties.map((specialty) => specialty.name).join(', ')
