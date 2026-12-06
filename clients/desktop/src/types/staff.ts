export type StaffSignInField = 'username' | 'password'

export interface StaffSignInRequest {
  username: string
  password: string
}

export interface StaffSignInResponse {
  name: string
  username: string
  role: string
}
