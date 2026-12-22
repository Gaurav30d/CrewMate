import { fromLocalInput, toLocalInput } from '../../lib/dates'
import type { CalendarStatus, Entry, EntryRequest } from './api'

export interface EntryFormValue {
  title: string
  scheduledAt: string
  platform: string
  status: CalendarStatus
  ideaId: string
  libraryItemId: string
  notes: string
}

export const toEntryForm = (entry: Entry): EntryFormValue => ({
  title: entry.title,
  scheduledAt: toLocalInput(entry.scheduledAt),
  platform: entry.platform ?? '',
  status: entry.status,
  ideaId: entry.ideaId ?? '',
  libraryItemId: entry.libraryItemId ?? '',
  notes: entry.notes ?? '',
})

export function validateEntry(value: EntryFormValue) {
  return {
    ...(!value.title.trim() && { title: 'Give it a title.' }),
    ...(!value.scheduledAt && { scheduledAt: 'Choose a date and time.' }),
  } as { title?: string; scheduledAt?: string }
}

export function entryFormToRequest(value: EntryFormValue, original?: Entry): EntryRequest {
  const untouched = original && value.scheduledAt === toLocalInput(original.scheduledAt)
  return {
    title: value.title.trim(),
    scheduledAt: untouched ? original.scheduledAt : fromLocalInput(value.scheduledAt)!,
    platform: value.platform.trim() || null,
    status: value.status,
    ideaId: value.ideaId || null,
    libraryItemId: value.libraryItemId || null,
    notes: value.notes.trim() || null,
  }
}
