/** Dates and times are shown as the clinic lives them, whatever the computer says. */
const ZONE = 'America/Guayaquil'

const time = new Intl.DateTimeFormat('es-EC', { timeZone: ZONE, hour: '2-digit', minute: '2-digit', hour12: false })
const shortDay = new Intl.DateTimeFormat('es-EC', { timeZone: ZONE, day: '2-digit', month: '2-digit', year: 'numeric' })
const isoDay = new Intl.DateTimeFormat('en-CA', { timeZone: ZONE })

export const formatTime = (instant: string) => time.format(new Date(instant))
export const dayInClinic = (instant: string) => isoDay.format(new Date(instant))
/** For reading; {@link dayInClinic} is the value a date input takes. */
export const dateTimeInClinic = (instant: string) => `${shortDay.format(new Date(instant))} ${formatTime(instant)}`
export const todayInClinic = () => isoDay.format(new Date())
export const timeInClinic = () => time.format(new Date())
