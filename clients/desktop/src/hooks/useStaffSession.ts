import { useOutletContext } from 'react-router-dom'
import type { StaffSignInResponse } from '../types/staff'

/** The signed-in staff identity, loaded once by the layout that wraps every signed-in page. */
export function useStaffSession(): StaffSignInResponse {
  return useOutletContext<StaffSignInResponse>()
}
