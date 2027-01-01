import type { BlockType, ClinicHours, ScheduleBlockInput } from '../types/schedule'
import { DEFAULT_HOURS } from './scheduleForm'

export const BLOCK_TYPES: ReadonlyArray<{ value: BlockType; label: string }> = [
  { value: 'SURGERY', label: 'Cirugía' },
  { value: 'ABSENCE', label: 'Ausencia' },
  { value: 'TRAINING', label: 'Capacitación' },
  { value: 'OTHER', label: 'Otro' },
]

export const REASON_MAX_LENGTH = 300

export function blockTypeLabel(type: BlockType): string {
  return BLOCK_TYPES.find((candidate) => candidate.value === type)?.label ?? type
}

export interface BlockFormValues {
  blockType: BlockType | ''
  startAt: string
  endAt: string
  reason: string
}

export type BlockFormErrors = Partial<Record<keyof BlockFormValues, string>>

export function emptyBlockForm(): BlockFormValues {
  return { blockType: '', startAt: '', endAt: '', reason: '' }
}

/**
 * The hours a block can start or end at: where the patients' times fall, counting from the opening in steps of each
 * service duration set by administration, plus the closing hour. Half hours while the durations are unknown.
 */
export function blockTimes(durations: number[], { opening, closing }: ClinicHours = DEFAULT_HOURS): string[] {
  const minutes = (time: string) => Number(time.slice(0, 2)) * 60 + Number(time.slice(3))
  const two = (value: number) => String(value).padStart(2, '0')
  const times = new Set([minutes(closing)])
  for (const duration of durations.length > 0 ? durations : [30]) {
    for (let at = minutes(opening); at < minutes(closing); at += duration) times.add(at)
  }
  return [...times].sort((a, b) => a - b).map((at) => `${two(Math.floor(at / 60))}:${two(at % 60)}`)
}

/** `value` is `yyyy-MM-ddTHH:mm`, with either part empty until it is chosen. */
function fieldError(value: string, moment: string, { opening, closing }: ClinicHours): string | undefined {
  const [date, time] = value.split('T')
  if (!date || !time) return `Elige la fecha y la hora de ${moment}.`
  const weekday = new Date(`${date}T12:00:00Z`).getUTCDay()
  if (weekday === 0 || weekday === 6) return 'Elige un día de lunes a viernes.'
  if (time < opening || time > closing) return `Elige una hora entre las ${opening} y las ${closing}.`
  return undefined
}

export function validateBlockForm(values: BlockFormValues, hours: ClinicHours = DEFAULT_HOURS): BlockFormErrors {
  const errors: BlockFormErrors = {}
  if (values.blockType === '') errors.blockType = 'Elige el tipo de bloqueo.'
  const startError = fieldError(values.startAt, 'inicio', hours)
  const endError = fieldError(values.endAt, 'fin', hours)
  if (startError) errors.startAt = startError
  if (endError) errors.endAt = endError
  if (!startError && !endError && new Date(values.startAt) >= new Date(values.endAt)) {
    errors.endAt = 'El fin debe ser posterior al inicio.'
  }
  if (values.reason.trim().length > REASON_MAX_LENGTH) {
    errors.reason = `El motivo no puede superar ${REASON_MAX_LENGTH} caracteres.`
  }
  return errors
}

/** The date fields hold local times; the service stores instants, so they are sent as UTC. */
export function toBlockInput(values: BlockFormValues): ScheduleBlockInput {
  const reason = values.reason.trim()
  return {
    blockType: values.blockType as BlockType,
    startAt: new Date(values.startAt).toISOString(),
    endAt: new Date(values.endAt).toISOString(),
    reason: reason === '' ? null : reason,
  }
}
