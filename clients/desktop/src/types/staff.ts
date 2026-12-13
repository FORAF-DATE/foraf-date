export type StaffSignInField = 'username' | 'password'

export interface StaffSignInRequest {
  username: string
  password: string
}

export interface StaffSignInResponse {
  username: string
  role: string
}
