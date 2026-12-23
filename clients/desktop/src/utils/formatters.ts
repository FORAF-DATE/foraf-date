/** Lower case without accents, to compare free text with names and codes. */
export function fold(text: string): string {
  return text.toLowerCase().normalize('NFD').replace(/\p{Diacritic}/gu, '')
}

const priceFormat = new Intl.NumberFormat('es-EC', { style: 'currency', currency: 'USD' })

export function formatPrice(price: number): string {
  return priceFormat.format(price)
}

/** A date and time as the staff reads them, for example `3 dic 2026, 9:30`. */
export function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString('es-EC', { dateStyle: 'medium', timeStyle: 'short' })
}
