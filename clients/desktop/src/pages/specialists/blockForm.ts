import type { BlockType, ScheduleBlockInput } from '../../types/schedule'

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

export function validateBlockForm(values: BlockFormValues): BlockFormErrors {
  const errors: BlockFormErrors = {}
  if (values.blockType === '') errors.blockType = 'Elige el tipo de bloqueo.'
  if (values.startAt === '') errors.startAt = 'Ingresa la fecha y hora de inicio.'
  if (values.endAt === '') errors.endAt = 'Ingresa la fecha y hora de fin.'
  if (values.startAt !== '' && values.endAt !== '' && new Date(values.startAt) >= new Date(values.endAt)) {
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

export function formatBlockDate(iso: string): string {
  return new Date(iso).toLocaleString('es-EC', { dateStyle: 'medium', timeStyle: 'short' })
}
