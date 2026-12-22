import type { Entry } from './api'

export const HOUR = 52
export const ENTRY_HEIGHT = 46
const ENTRY_MINUTES = (ENTRY_HEIGHT / HOUR) * 60

export const minutesOf = (date: Date) => date.getHours() * 60 + date.getMinutes()

export interface Placed {
  entry: Entry
  top: number
  lane: number
  lanes: number
}

/** Entries have a start but no length, so each gets a fixed height. Ones that would collide share the width. */
export function placeEntries(entries: Entry[]): Placed[] {
  const sorted = [...entries].sort((a, b) => Date.parse(a.scheduledAt) - Date.parse(b.scheduledAt))
  const placed: Placed[] = []
  let cluster: Placed[] = []
  let laneEnds: number[] = []
  const close = () => {
    cluster.forEach((item) => (item.lanes = laneEnds.length))
    cluster = []
    laneEnds = []
  }
  for (const entry of sorted) {
    // Late entries move up slightly so they stay inside the day.
    const start = Math.min(minutesOf(new Date(entry.scheduledAt)), 24 * 60 - ENTRY_MINUTES)
    if (cluster.length && laneEnds.every((end) => end <= start)) close()
    const free = laneEnds.findIndex((end) => end <= start)
    const lane = free === -1 ? laneEnds.length : free
    laneEnds[lane] = start + ENTRY_MINUTES
    const item = { entry, top: (start / 60) * HOUR, lane, lanes: 1 }
    cluster.push(item)
    placed.push(item)
  }
  close()
  return placed
}

/** The half hour under the pointer. */
export function timeAt(day: Date, offsetY: number) {
  const halfHours = Math.max(0, Math.min(47, Math.floor(offsetY / (HOUR / 2))))
  return new Date(day.getFullYear(), day.getMonth(), day.getDate(), Math.floor(halfHours / 2), (halfHours % 2) * 30)
}
