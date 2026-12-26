/** Dates and times are shown as the clinic lives them, whatever the device says. */
const ZONE = 'America/Guayaquil'

const day = new Intl.DateTimeFormat('es-EC', { timeZone: ZONE, weekday: 'long', day: 'numeric', month: 'long' })
const time = new Intl.DateTimeFormat('es-EC', { timeZone: ZONE, hour: '2-digit', minute: '2-digit', hour12: false })
const isoDay = new Intl.DateTimeFormat('en-CA', { timeZone: ZONE })

export const formatDay = (instant: string) => day.format(new Date(instant))
export const formatTime = (instant: string) => time.format(new Date(instant))
export const todayInClinic = () => isoDay.format(new Date())

export function addDays(date: string, days: number): string {
  const next = new Date(`${date}T12:00:00Z`)
  next.setUTCDate(next.getUTCDate() + days)
  return next.toISOString().slice(0, 10)
}

/** `m:ss` */
export function formatCountdown(seconds: number): string {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}
