/** A staff account the administrator can enable or disable in the directory. */
export interface StaffAccount {
  username: string
  displayName: string
  role: string
  enabled: boolean
  /** Null or missing until the person has signed in for the first time. */
  userId?: string | null
}
