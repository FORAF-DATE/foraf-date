import { RECORDS_STREAM } from '../../shared/bridge'
import type { ClinicalContent, Consultation, HistoryEntry } from '../types/record'
import { apiRequest } from './apiClient'
import { followAgenda } from './liveUpdates'

const service = 'records' as const

export function readAppointmentRecord(appointmentId: string): Promise<HistoryEntry> {
  return apiRequest({ service, method: 'GET', path: `consultations/by-appointment/${appointmentId}` })
}

export function readHistory(patientId: string): Promise<HistoryEntry[]> {
  return apiRequest({ service, method: 'GET', path: `patients/${patientId}/history` })
}

/** `version` is the one read with the draft, or null while the appointment has no record. */
export function saveDraft(appointmentId: string, version: number | null,
  content: ClinicalContent): Promise<Consultation> {
  return apiRequest({ service, method: 'PUT', path: `consultations/by-appointment/${appointmentId}`,
    body: { version, ...content } })
}

export function signConsultation(id: string, version: number): Promise<Consultation> {
  return apiRequest({ service, method: 'POST', path: `consultations/${id}/sign`, body: { version } })
}

export function addNote(id: string, note: string, visibleToPatient: boolean): Promise<Consultation> {
  return apiRequest({ service, method: 'POST', path: `consultations/${id}/addenda`,
    body: { note, visibleToPatient } })
}

export function followRecords(onChange: () => void): () => void {
  return followAgenda(RECORDS_STREAM, onChange)
}
