import type { StaffAccount } from '../types/staffAccount'
import { apiRequest } from './apiClient'

/** Every call carries the administrator's password: MS-Auth uses it once to act on the directory and keeps nothing. */
export function listStaffAccounts(password: string): Promise<StaffAccount[]> {
  return apiRequest<StaffAccount[]>({ service: 'auth', method: 'POST', path: 'staff/accounts/list', body: { password } })
}

export function setStaffAccountEnabled(username: string, enabled: boolean, password: string): Promise<StaffAccount> {
  return apiRequest<StaffAccount>({
    service: 'auth',
    method: 'POST',
    path: `staff/accounts/${encodeURIComponent(username)}/${enabled ? 'enable' : 'disable'}`,
    body: { password },
  })
}
