/** Day of the week as MS-MedicalProfessionals numbers it: 1 is Monday and 7 is Sunday. */
export interface ScheduleSlot {
  id: string
  dayOfWeek: number
  /** `HH:mm:ss`, local to the clinic. */
  startTime: string
  endTime: string
}

export interface WeeklySchedule {
  specialistId: string
  schedules: ScheduleSlot[]
}

export interface ScheduleSlotInput {
  dayOfWeek: number
  startTime: string
  endTime: string
}

export type BlockType = 'SURGERY' | 'ABSENCE' | 'TRAINING' | 'OTHER'
type BlockStatus = 'ACTIVE' | 'RELEASED'

export interface ScheduleBlock {
  id: string
  specialistId: string
  blockType: BlockType
  startAt: string
  endAt: string
  reason: string | null
  status: BlockStatus
  createdBy: string
  releasedAt: string | null
  createdAt: string
  updatedAt: string
}

export interface ScheduleBlockInput {
  blockType: BlockType
  startAt: string
  endAt: string
  reason: string | null
}

/** When the clinic opens and closes, Monday to Friday, as `HH:mm`. */
export interface ClinicHours {
  opening: string
  closing: string
}
