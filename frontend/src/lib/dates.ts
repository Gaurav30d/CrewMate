/** Date helpers in the viewer's own time zone. The API speaks UTC instants. */
import type { Instant, LocalDate } from '../types/api'

export const startOfDay = (date: Date) => new Date(date.getFullYear(), date.getMonth(), date.getDate())

/** Calendar-day arithmetic, so days with a clock change still work. */
export const addDays = (date: Date, days: number) =>
  new Date(date.getFullYear(), date.getMonth(), date.getDate() + days, date.getHours(), date.getMinutes())

/** Last millisecond of the day: the API's `to` filter is inclusive. */
export const endOfDay = (date: Date) => new Date(addDays(startOfDay(date), 1).getTime() - 1)

export const startOfWeek = (date: Date) => addDays(startOfDay(date), -((date.getDay() + 6) % 7))

export const sameDay = (a: Date, b: Date) => startOfDay(a).getTime() === startOfDay(b).getTime()

const pad = (n: number) => String(n).padStart(2, '0')

export const toDateParam = (date: Date): LocalDate =>
  `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`

export function fromDateParam(value: string | null): Date | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value ?? '')
  if (!match) return null
  const date = new Date(+match[1], +match[2] - 1, +match[3])
  return toDateParam(date) === value ? date : null
}

/** Value for <input type="datetime-local">. */
export const toLocalInput = (instant: Instant | null | undefined) => {
  if (!instant) return ''
  const date = new Date(instant)
  return `${toDateParam(date)}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

export const fromLocalInput = (value: string): Instant | null => (value ? new Date(value).toISOString() : null)

const format = (options: Intl.DateTimeFormatOptions) => {
  const formatter = new Intl.DateTimeFormat('en-GB', options)
  return (value: Date | Instant) => formatter.format(typeof value === 'string' ? new Date(value) : value)
}

export const formatTime = format({ hour: '2-digit', minute: '2-digit' })
export const formatDay = format({ weekday: 'short', day: 'numeric' })
export const formatDate = format({ day: 'numeric', month: 'short', year: 'numeric' })
export const formatLongDate = format({ weekday: 'long', day: 'numeric', month: 'long' })
export const formatDateTime = format({ weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
const formatShort = format({ weekday: 'short', day: 'numeric', month: 'short' })

/** Formats a date-only value without shifting it into another time zone. */
export const formatLocalDate = (value: LocalDate) => {
  const date = fromDateParam(value)
  return date ? format({ day: 'numeric', month: 'short' })(date) : value
}

export function relativeDay(value: Instant, now = new Date()) {
  const date = new Date(value)
  if (sameDay(date, now)) return 'Today'
  if (sameDay(date, addDays(now, -1))) return 'Yesterday'
  if (sameDay(date, addDays(now, 1))) return 'Tomorrow'
  return formatShort(date)
}

export const relativeDateTime = (value: Instant, now = new Date()) => `${relativeDay(value, now)}, ${formatTime(value)}`

export function weekLabel(monday: Date) {
  const sunday = addDays(monday, 6)
  const month = format({ month: 'long' })
  const year = sunday.getFullYear()
  return monday.getMonth() === sunday.getMonth()
    ? `${monday.getDate()} to ${sunday.getDate()} ${month(sunday)} ${year}`
    : `${monday.getDate()} ${month(monday)} to ${sunday.getDate()} ${month(sunday)} ${year}`
}

/** Names the years only when a period spans two of them. */
export function formatPeriod(start: LocalDate, end: LocalDate) {
  if (start.slice(0, 4) === end.slice(0, 4)) return `${formatLocalDate(start)} to ${formatLocalDate(end)}`
  const withYear = (value: LocalDate) => formatDate(`${value}T00:00:00`)
  return `${withYear(start)} to ${withYear(end)}`
}
