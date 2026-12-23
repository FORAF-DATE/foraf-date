export interface CreatePatientProfile {
  fullName: string
  identificationNumber: string
  birthDate: string
  mobileNumber: string
  contactEmail: string
  address?: string
}

export interface PatientProfile {
  fullName: string
  identificationNumber: string
  birthDate: string
  mobileNumber: string
  contactEmail: string | null
  address: string | null
}

export interface UpdatePatientProfile {
  mobileNumber?: string
  contactEmail?: string | null
  address?: string | null
}
