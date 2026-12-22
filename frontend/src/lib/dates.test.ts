import { describe, expect, it } from 'vitest'
import { addDays, endOfDay, fromDateParam, formatPeriod, fromLocalInput, sameDay, startOfWeek, toDateParam, toLocalInput } from './dates'

describe('dates', () => {
  it('starts the week on Monday, including for a Sunday', () => {
    expect(toDateParam(startOfWeek(new Date(2026, 11, 27, 15)))).toBe('2026-12-21')
    expect(toDateParam(startOfWeek(new Date(2026, 11, 21, 0)))).toBe('2026-12-21')
  })
  it('keeps the local day when reading and writing dates', () => {
    expect(toDateParam(fromDateParam('2026-03-01')!)).toBe('2026-03-01')
    expect(fromDateParam('nonsense')).toBeNull()
  })
  it('converts between input values and instants without shifting the time', () => {
    const iso = fromLocalInput('2026-12-22T09:30')!
    expect(toLocalInput(iso)).toBe('2026-12-22T09:30')
  })
  it('ends a day before the next one begins', () => {
    const day = new Date(2026, 11, 22, 8)
    expect(sameDay(endOfDay(day), day)).toBe(true)
    expect(endOfDay(day) < addDays(new Date(2026, 11, 22), 1)).toBe(true)
  })
  it('names the years when a period spans two', () => {
    expect(formatPeriod('2026-11-23', '2026-12-20')).toBe('23 Nov to 20 Dec')
    expect(formatPeriod('2025-12-21', '2026-12-20')).toBe('21 Dec 2025 to 20 Dec 2026')
  })
})
