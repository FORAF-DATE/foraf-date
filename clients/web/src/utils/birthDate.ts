/** Converts `DD/MM/AAAA` to `AAAA-MM-DD`; empty when it is not a real date up to today. */
export function toBirthDate(value: string): string {
  const parts = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(value)
  if (!parts) return ''
  const [, day, month, year] = parts
  const iso = `${year}-${month}-${day}`
  const date = new Date(`${iso}T00:00:00Z`)
  const now = new Date()
  const today = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
  return Number.isFinite(date.getTime()) && date.toISOString().startsWith(iso) && iso <= today ? iso : ''
}

/** Converts `AAAA-MM-DD` to `DD/MM/AAAA`. */
export function fromBirthDate(value: string): string {
  const parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  return parts ? `${parts[3]}/${parts[2]}/${parts[1]}` : ''
}

/** Keeps only the digits and writes the slashes: 12081996 becomes 12/08/1996. */
export function maskBirthDate(value: string): string {
  const digits = value.replace(/\D/g, '').slice(0, 8)
  return [digits.slice(0, 2), digits.slice(2, 4), digits.slice(4)].filter(Boolean).join('/')
}
