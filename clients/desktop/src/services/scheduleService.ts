import type { ClinicHours, ScheduleBlock, ScheduleBlockInput, ScheduleSlotInput, WeeklySchedule } from '../types/schedule'
import { apiRequest } from './apiClient'

export function getWeeklySchedule(specialistId: string): Promise<WeeklySchedule> {
  return apiRequest<WeeklySchedule>({ service: 'medp', method: 'GET', path: `specialists/${specialistId}/schedules` })
}

/** Replaces the whole weekly schedule with the given slots. */
export function replaceWeeklySchedule(specialistId: string, schedules: ScheduleSlotInput[]): Promise<WeeklySchedule> {
  return apiRequest<WeeklySchedule>({
    service: 'medp',
    method: 'PUT',
    path: `specialists/${specialistId}/schedules`,
    body: { schedules },
  })
}

export function listBlocks(specialistId: string): Promise<ScheduleBlock[]> {
  return apiRequest<ScheduleBlock[]>({ service: 'medp', method: 'GET', path: `specialists/${specialistId}/blocks` })
}

export function createBlock(specialistId: string, input: ScheduleBlockInput): Promise<ScheduleBlock> {
  return apiRequest<ScheduleBlock>({
    service: 'medp',
    method: 'POST',
    path: `specialists/${specialistId}/blocks`,
    body: input,
  })
}

/** Releases the block: it stays in the history as released and the hours become available again. */
export function releaseBlock(specialistId: string, blockId: string): Promise<ScheduleBlock> {
  return apiRequest<ScheduleBlock>({
    service: 'medp',
    method: 'DELETE',
    path: `specialists/${specialistId}/blocks/${blockId}`,
  })
}

export function getClinicHours(): Promise<ClinicHours> {
  return apiRequest<ClinicHours>({ service: 'medp', method: 'GET', path: 'clinic-hours' })
}

export function saveClinicHours(hours: ClinicHours): Promise<ClinicHours> {
  return apiRequest<ClinicHours>({ service: 'medp', method: 'PUT', path: 'clinic-hours', body: hours })
}
