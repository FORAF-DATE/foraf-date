/** Dates and times are shown as the clinic lives them, whatever the computer says. */
const ZONE = 'America/Guayaquil'

const time = new Intl.DateTimeFormat('es-EC', { timeZone: ZONE, hour: '2-digit', minute: '2-digit', hour12: false })
const isoDay = new Intl.DateTimeFormat('en-CA', { timeZone: ZONE })

export const formatTime = (instant: string) => time.format(new Date(instant))
export const dayInClinic = (instant: string) => isoDay.format(new Date(instant))
export const todayInClinic = () => isoDay.format(new Date())
export const timeInClinic = () => time.format(new Date())
