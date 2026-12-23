export type ApiField = 'username' | 'password' | 'passwordConfirmation'

export interface PatientRegistrationRequest {
  username: string
  password: string
  passwordConfirmation: string
}

export interface PatientSignInRequest {
  username: string
  password: string
}

/** The account a patient session belongs to, returned by registration, sign-in and the current-session lookup. */
export interface PatientIdentity {
  username: string
}
