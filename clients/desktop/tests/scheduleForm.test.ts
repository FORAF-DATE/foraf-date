import { describe, expect, it } from 'vitest'
import {
  describeDay,
  emptyWeek,
  slotsFromWeek,
  weekDates,
  weekFromSlots,
} from '../src/utils/scheduleForm'
import {
  blockTimes,
  emptyBlockForm,
  toBlockInput,
  validateBlockForm,
  type BlockFormValues,
} from '../src/utils/blockForm'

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

  it('describe un día con tramos y uno sin atención', () => {
    expect(describeDay([{ start: '08:00', end: '12:00' }, { start: '14:00', end: '18:00' }])).toBe('08:00 – 12:00, 14:00 – 18:00')
    expect(describeDay([])).toBe('Sin atención')
  })
})

describe('Bloqueos de la agenda (MEDP-FE-01)', () => {
  it('ofrece las horas según la duración de los servicios, de la apertura al cierre', () => {
    expect(blockTimes([20]).slice(0, 4)).toEqual(['08:00', '08:20', '08:40', '09:00'])
    expect(blockTimes([45]).slice(-3)).toEqual(['13:15', '14:00', '14:45', '15:00'].slice(-3))
    expect(blockTimes([])).toContain('08:30')
  })

  function valid(overrides: Partial<BlockFormValues> = {}): BlockFormValues {
    return { blockType: 'SURGERY', startAt: '2026-12-21T08:00', endAt: '2026-12-21T12:00', reason: '', ...overrides }
  }

  it('acepta un bloqueo completo y exige tipo, inicio y fin', () => {
    expect(validateBlockForm(valid())).toEqual({})
    expect(validateBlockForm(emptyBlockForm())).toEqual({
      blockType: 'Elige el tipo de bloqueo.',
      startAt: 'Elige la fecha y la hora de inicio.',
      endAt: 'Elige la fecha y la hora de fin.',
    })
  })

  it('exige que el fin sea posterior al inicio', () => {
    expect(validateBlockForm(valid({ endAt: '2026-12-21T08:00' })).endAt).toBe('El fin debe ser posterior al inicio.')
    expect(validateBlockForm(valid({ endAt: '2026-12-18T08:00' })).endAt).toBe('El fin debe ser posterior al inicio.')
  })

  it('limita la longitud del motivo', () => {
    expect(validateBlockForm(valid({ reason: 'm'.repeat(300) })).reason).toBeUndefined()
    expect(validateBlockForm(valid({ reason: 'm'.repeat(301) })).reason).toBe('El motivo no puede superar 300 caracteres.')
  })

  it('arma la petición con instantes UTC y el motivo vacío como nulo', () => {
    const input = toBlockInput(valid({ reason: '  Congreso  ' }))
    expect(input.reason).toBe('Congreso')
    expect(input.startAt).toBe(new Date('2026-12-21T08:00').toISOString())
    expect(input.endAt).toBe(new Date('2026-12-21T12:00').toISOString())
    expect(toBlockInput(valid()).reason).toBeNull()
  })
})

describe('Fechas de la semana del horario (FOR-304)', () => {
  it('da las fechas de lunes a viernes y, en fin de semana, las de la semana siguiente', () => {
    expect(weekDates('2026-12-30')).toEqual(weekDates('2026-12-28'))
    expect(weekDates('2026-12-26')).toEqual(weekDates('2026-12-28'))
    expect(weekDates('2026-12-28')[1]).toMatch(/^28/)
    expect(weekDates('2026-12-28')[5]).toMatch(/^1 /)
  })
})
