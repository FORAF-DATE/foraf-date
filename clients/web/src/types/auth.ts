export type ApiField = 'username' | 'password' | 'passwordConfirmation'

export interface PatientRegistrationRequest {
  username: string
  password: string
  passwordConfirmation: string
}

export interface PatientRegistrationResponse {
  username: string
}

export interface PatientSignInRequest {
  username: string
  password: string
}

export interface PatientSignInResponse {
  token: string
  username: string
}

export interface PatientMeResponse {
  username: string
}
