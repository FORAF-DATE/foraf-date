import type { ScheduleSlot, ScheduleSlotInput, WeeklySchedule } from '../types/schedule'

export const DAYS: ReadonlyArray<{ day: number; label: string }> = [
  { day: 1, label: 'Lunes' },
  { day: 2, label: 'Martes' },
  { day: 3, label: 'Miércoles' },
  { day: 4, label: 'Jueves' },
  { day: 5, label: 'Viernes' },
  { day: 6, label: 'Sábado' },
  { day: 7, label: 'Domingo' },
]

interface TimeRange {
  start: string
  end: string
}

/** The ranges of each day, keyed by day number; a day without ranges has no attention. */
export type DayRanges = Record<number, TimeRange[]>

export const DEFAULT_RANGE: TimeRange = { start: '08:00', end: '12:00' }

/** The service answers `HH:mm:ss`; the time fields work with `HH:mm`. */
function hourMinute(time: string): string {
  return time.slice(0, 5)
}

export function emptyWeek(): DayRanges {
  return Object.fromEntries(DAYS.map(({ day }) => [day, []]))
}

export function weekFromSlots(slots: ScheduleSlot[]): DayRanges {
  const week = emptyWeek()
  for (const slot of slots) {
    week[slot.dayOfWeek] = [...(week[slot.dayOfWeek] ?? []), { start: hourMinute(slot.startTime), end: hourMinute(slot.endTime) }]
  }
  for (const day of Object.keys(week)) week[Number(day)].sort((a, b) => a.start.localeCompare(b.start))
  return week
}

export function slotsFromWeek(week: DayRanges): ScheduleSlotInput[] {
  return DAYS.flatMap(({ day }) => (week[day] ?? []).map((range) => ({ dayOfWeek: day, startTime: range.start, endTime: range.end })))
}

/** One Spanish message per day with a problem: an empty or reversed range, or two ranges that cross. */
export function validateWeek(week: DayRanges): Record<number, string> {
  const errors: Record<number, string> = {}
  for (const { day } of DAYS) {
    const ranges = week[day] ?? []
    if (ranges.some((range) => range.start === '' || range.end === '')) {
      errors[day] = 'Completa la hora de inicio y de fin de cada tramo.'
      continue
    }
    if (ranges.some((range) => range.start >= range.end)) {
      errors[day] = 'La hora de inicio debe ser anterior a la hora de fin.'
      continue
    }
    const sorted = [...ranges].sort((a, b) => a.start.localeCompare(b.start))
    if (sorted.some((range, index) => index > 0 && range.start < sorted[index - 1].end)) {
      errors[day] = 'Los tramos de este día se cruzan.'
    }
  }
  return errors
}

/** A readable summary of one day, such as `08:00 – 12:00, 14:00 – 18:00`. */
export function describeDay(ranges: TimeRange[]): string {
  return ranges.length === 0 ? 'Sin atención' : ranges.map((range) => `${range.start} – ${range.end}`).join(', ')
}

export function sameHours(a: WeeklySchedule, b: WeeklySchedule): boolean {
  return JSON.stringify(weekFromSlots(a.schedules)) === JSON.stringify(weekFromSlots(b.schedules))
}
