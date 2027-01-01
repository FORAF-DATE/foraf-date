import { apiRequest, resolveBaseUrl } from './apiClient'
import { watch } from './liveNotices'
import type { PatientRecord } from '../types/record'
import { BookingError } from '../utils/bookingError'

const RECORDS = resolveBaseUrl(import.meta.env.VITE_RECORDS_API_BASE_URL, '/api/v1/records')

async function read<T>(url: string): Promise<T> {
  const response = await apiRequest(url).catch(() => {
    throw new BookingError(0)
  })
  if (!response.ok) throw new BookingError(response.status)
  return await response.json() as T
}

export const getMyRecords = () => read<PatientRecord[]>(`${RECORDS}/me`)

export const getMyRecord = (id: string) => read<PatientRecord>(`${RECORDS}/me/${encodeURIComponent(id)}`)

export function watchRecords(onChange: () => void): () => void {
  return watch(`${RECORDS}/stream`, 'records-changed', onChange)
}
