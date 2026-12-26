import type { AppointmentRules } from '../types/appointment'

/** Each rule with its label and the range MS-Appointments accepts. */
export const RULE_FIELDS: { name: keyof AppointmentRules; label: string; min: number; max: number }[] = [
  { name: 'holdMinutes', label: 'Apartado temporal (minutos)', min: 1, max: 60 },
  { name: 'minimumNoticeMinutes', label: 'Anticipación mínima (minutos)', min: 0, max: 10080 },
  { name: 'bookingHorizonDays', label: 'Reserva con hasta (días de anticipación)', min: 1, max: 365 },
  { name: 'changeDeadlineHours', label: 'Plazo para cambiar o cancelar (horas antes)', min: 0, max: 720 },
  { name: 'maximumReschedules', label: 'Máximo de reprogramaciones', min: 0, max: 10 },
  { name: 'checkInOpensMinutes', label: 'Check-in desde (minutos antes)', min: 0, max: 240 },
  { name: 'checkInClosesMinutes', label: 'Check-in hasta y «No asistió» (minutos después)', min: 0, max: 240 },
]

export type RuleValues = Record<keyof AppointmentRules, string>

export const toValues = (rules: AppointmentRules) =>
  Object.fromEntries(RULE_FIELDS.map(({ name }) => [name, String(rules[name])])) as RuleValues

/** The message of the first problem, or `null` when every value can be saved. */
export function validateRules(values: RuleValues): string | null {
  if (RULE_FIELDS.some(({ name }) => !values[name].trim())) return 'Completa los campos obligatorios.'
  const invalid = RULE_FIELDS.some(({ name, min, max }) => {
    const value = Number(values[name])
    return !Number.isInteger(value) || value < min || value > max
  })
  return invalid ? 'Ingresa un valor válido.' : null
}

export const toRules = (values: RuleValues) =>
  Object.fromEntries(RULE_FIELDS.map(({ name }) => [name, Number(values[name])])) as unknown as AppointmentRules
