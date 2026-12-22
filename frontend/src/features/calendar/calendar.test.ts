import { describe, expect, it } from 'vitest'
import { todayItems } from '../dashboard/today'
import { entryMark, type Entry } from './api'
import { entryFormToRequest, toEntryForm } from './entryForm'
import { HOUR, placeEntries, timeAt } from './layout'

const now = new Date(2026, 11, 22, 12)
const entry = (id: string, hour: number, minute = 0, extra: Partial<Entry> = {}) =>
  ({ id, title: id, scheduledAt: new Date(2026, 11, 22, hour, minute).toISOString(), platform: null, status: 'PLANNED', ideaId: null, libraryItemId: null, notes: null, ...extra }) as Entry

describe('calendar', () => {
  it('puts entries that would overlap side by side, and only those', () => {
    const placed = placeEntries([entry('b', 9, 15), entry('a', 9), entry('c', 14)])
    expect(placed.map((p) => [p.entry.id, p.lane, p.lanes])).toEqual([['a', 0, 2], ['b', 1, 2], ['c', 0, 1]])
    expect(placed[2].top).toBe(14 * HOUR)
  })
  it('snaps a click to the half hour and stays within the day', () => {
    expect(timeAt(now, HOUR * 9.7)).toEqual(new Date(2026, 11, 22, 9, 30))
    expect(timeAt(now, 99_999)).toEqual(new Date(2026, 11, 22, 23, 30))
  })
  it('never turns a passed slot into “published” by itself', () => {
    expect(entryMark(entry('late', 9), now)).toEqual({ mark: 'loose', label: 'Slot passed' })
    expect(entryMark(entry('done', 9, 0, { status: 'PUBLISHED' }), now).mark).toBe('done')
  })
  it('keeps links when only the title changes', () => {
    const original = entry('x', 9, 0, { ideaId: 'idea-1', libraryItemId: 'item-1' })
    expect(entryFormToRequest({ ...toEntryForm(original), title: 'New' }, original)).toMatchObject({ title: 'New', ideaId: 'idea-1', libraryItemId: 'item-1', scheduledAt: original.scheduledAt })
  })
  it('lists what is ahead today in order, leaving out cancelled and passed slots', () => {
    const items = todayItems([], [entry('evening', 19), entry('missed', 8), entry('off', 15, 0, { status: 'CANCELLED' }), entry('soon', 13)], now)
    expect(items.map((i) => i.kind === 'entry' && i.entry.id)).toEqual(['soon', 'evening'])
  })
})
