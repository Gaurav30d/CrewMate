import { slotPassed, type Entry } from './api'

export const entryStyle = (entry: Entry, now: Date) =>
  slotPassed(entry, now)
    ? 'border-mustard-ink bg-mustard-soft'
    : {
        PLANNED: 'border-dashed border-line-strong bg-white',
        READY: 'border-sage-ink bg-sage-soft',
        PUBLISHED: 'border-ink bg-ink text-white',
        CANCELLED: 'border-line-strong bg-surface text-ink-muted line-through',
      }[entry.status]
