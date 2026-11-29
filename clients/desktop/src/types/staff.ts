export type StaffSignInField = 'username' | 'password'

export interface StaffSignInRequest {
  username: string
  password: string
}

export interface StaffSignInResponse {
  token: string
  name: string
  username: string
  role: string
}
