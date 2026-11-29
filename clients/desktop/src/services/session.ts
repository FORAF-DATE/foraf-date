export interface StaffSession {
  token: string
  name: string
  username: string
  role: string
}

export const STAFF_SESSION_KEY = 'foraf-date.staff.session'

export function getStaffSession(): StaffSession | null {
  try {
    const raw = sessionStorage.getItem(STAFF_SESSION_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as unknown
    if (
      parsed !== null &&
      typeof parsed === 'object' &&
      'token' in parsed &&
      typeof parsed.token === 'string' &&
      'name' in parsed &&
      typeof parsed.name === 'string' &&
      'username' in parsed &&
      typeof parsed.username === 'string' &&
      'role' in parsed &&
      typeof parsed.role === 'string'
    ) {
      return {
        token: parsed.token,
        name: parsed.name,
        username: parsed.username,
        role: parsed.role,
      }
    }
    return null
  } catch {
    return null
  }
}

export function setStaffSession(session: StaffSession): void {
  try {
    sessionStorage.setItem(STAFF_SESSION_KEY, JSON.stringify(session))
  } catch {
    return
  }
}

export function clearStaffSession(): void {
  try {
    sessionStorage.removeItem(STAFF_SESSION_KEY)
  } catch {
    return
  }
}
