import { describe, expect, it } from 'vitest'
import {
  describeDay,
  emptyWeek,
  slotsFromWeek,
  validateWeek,
  weekFromSlots,
} from '../src/pages/specialists/scheduleForm'
import {
  emptyBlockForm,
  toBlockInput,
  validateBlockForm,
  type BlockFormValues,
} from '../src/pages/specialists/blockForm'

describe('Horario semanal del especialista (MEDP-FE-01)', () => {
  it('agrupa los tramos del servicio por día y los ordena por hora', () => {
    const week = weekFromSlots([
      { id: '1', dayOfWeek: 1, startTime: '14:00:00', endTime: '18:00:00' },
      { id: '2', dayOfWeek: 1, startTime: '08:00:00', endTime: '12:00:00' },
      { id: '3', dayOfWeek: 5, startTime: '09:30:00', endTime: '13:00:00' },
    ])
    expect(week[1]).toEqual([{ start: '08:00', end: '12:00' }, { start: '14:00', end: '18:00' }])
    expect(week[5]).toEqual([{ start: '09:30', end: '13:00' }])
    expect(week[2]).toEqual([])
  })

  it('convierte la semana en la petición, en orden de día', () => {
    const week = { ...emptyWeek(), 3: [{ start: '08:00', end: '12:00' }], 1: [{ start: '14:00', end: '18:00' }] }
    expect(slotsFromWeek(week)).toEqual([
      { dayOfWeek: 1, startTime: '14:00', endTime: '18:00' },
      { dayOfWeek: 3, startTime: '08:00', endTime: '12:00' },
    ])
  })

  it('acepta una semana vacía, tramos seguidos y varios tramos sin cruce', () => {
    expect(validateWeek(emptyWeek())).toEqual({})
    expect(validateWeek({ ...emptyWeek(), 1: [{ start: '08:00', end: '12:00' }, { start: '12:00', end: '16:00' }] })).toEqual({})
  })

  it('rechaza tramos incompletos, invertidos o cruzados', () => {
    expect(validateWeek({ ...emptyWeek(), 1: [{ start: '', end: '12:00' }] })[1]).toBe('Completa la hora de inicio y de fin de cada tramo.')
    expect(validateWeek({ ...emptyWeek(), 2: [{ start: '12:00', end: '12:00' }] })[2]).toBe('La hora de inicio debe ser anterior a la hora de fin.')
    expect(validateWeek({ ...emptyWeek(), 3: [{ start: '08:00', end: '12:00' }, { start: '11:00', end: '15:00' }] })[3])
      .toBe('Los tramos de este día se cruzan.')
  })

  it('describe un día con tramos y uno sin atención', () => {
    expect(describeDay([{ start: '08:00', end: '12:00' }, { start: '14:00', end: '18:00' }])).toBe('08:00 – 12:00, 14:00 – 18:00')
    expect(describeDay([])).toBe('Sin atención')
  })
})

describe('Bloqueos de la agenda (MEDP-FE-01)', () => {
  function valid(overrides: Partial<BlockFormValues> = {}): BlockFormValues {
    return { blockType: 'SURGERY', startAt: '2026-12-20T08:00', endAt: '2026-12-20T12:00', reason: '', ...overrides }
  }

  it('acepta un bloqueo completo y exige tipo, inicio y fin', () => {
    expect(validateBlockForm(valid())).toEqual({})
    expect(validateBlockForm(emptyBlockForm())).toEqual({
      blockType: 'Elige el tipo de bloqueo.',
      startAt: 'Ingresa la fecha y hora de inicio.',
      endAt: 'Ingresa la fecha y hora de fin.',
    })
  })

  it('exige que el fin sea posterior al inicio', () => {
    expect(validateBlockForm(valid({ endAt: '2026-12-20T08:00' })).endAt).toBe('El fin debe ser posterior al inicio.')
    expect(validateBlockForm(valid({ endAt: '2026-12-19T08:00' })).endAt).toBe('El fin debe ser posterior al inicio.')
  })

  it('limita la longitud del motivo', () => {
    expect(validateBlockForm(valid({ reason: 'm'.repeat(300) })).reason).toBeUndefined()
    expect(validateBlockForm(valid({ reason: 'm'.repeat(301) })).reason).toBe('El motivo no puede superar 300 caracteres.')
  })

  it('arma la petición con instantes UTC y el motivo vacío como nulo', () => {
    const input = toBlockInput(valid({ reason: '  Congreso  ' }))
    expect(input.reason).toBe('Congreso')
    expect(input.startAt).toBe(new Date('2026-12-20T08:00').toISOString())
    expect(input.endAt).toBe(new Date('2026-12-20T12:00').toISOString())
    expect(toBlockInput(valid()).reason).toBeNull()
  })
})
