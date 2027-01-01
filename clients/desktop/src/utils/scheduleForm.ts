import type { ClinicHours, ScheduleSlot, ScheduleSlotInput, WeeklySchedule } from '../types/schedule'

export const DAYS: ReadonlyArray<{ day: number; label: string }> = [
  { day: 1, label: 'Lunes' },
  { day: 2, label: 'Martes' },
  { day: 3, label: 'Miércoles' },
  { day: 4, label: 'Jueves' },
  { day: 5, label: 'Viernes' },
]

/** The hours shown while the clinic's are being read; the service refuses anything outside the real ones. */
export const DEFAULT_HOURS: ClinicHours = { opening: '08:00', closing: '15:00' }

interface TimeRange {
  start: string
  end: string
}

/** The ranges of each day, keyed by day number; a day without ranges has no attention. */
export type DayRanges = Record<number, TimeRange[]>

/** An attended day covers the whole working day; the hours off are blocked. */
export const workingDay = ({ opening, closing }: ClinicHours): TimeRange => ({ start: opening, end: closing })

/** The service answers `HH:mm:ss`; the time fields work with `HH:mm`. */
function hourMinute(time: string): string {
  return time.slice(0, 5)
}

const shortDate = new Intl.DateTimeFormat('es-EC', { day: 'numeric', month: 'short', timeZone: 'UTC' })

/** The dates, Monday to Friday, of the week that holds `today` (`yyyy-MM-dd`); on a weekend, of the next one. */
export function weekDates(today: string): Record<number, string> {
  const date = new Date(`${today}T12:00:00Z`)
  const weekday = date.getUTCDay()
  const toMonday = weekday === 0 ? 1 : weekday === 6 ? 2 : 1 - weekday
  return Object.fromEntries(DAYS.map(({ day }) =>
    [day, shortDate.format(new Date(date.getTime() + (toMonday + day - 1) * 86_400_000))]))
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

/** A readable summary of one day, such as `08:00 – 12:00, 14:00 – 18:00`. */
export function describeDay(ranges: TimeRange[]): string {
  return ranges.length === 0 ? 'Sin atención' : ranges.map((range) => `${range.start} – ${range.end}`).join(', ')
}

export function sameHours(a: WeeklySchedule, b: WeeklySchedule): boolean {
  return JSON.stringify(weekFromSlots(a.schedules)) === JSON.stringify(weekFromSlots(b.schedules))
}
