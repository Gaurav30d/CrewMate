import { addDays, fromDateParam, toDateParam } from '../../lib/dates'
import type { LocalDate } from '../../types/api'
import type { Metrics } from './api'

const number = new Intl.NumberFormat('en-GB')
export const formatNumber = (n: number) => number.format(n)
export const formatDuration = (seconds: number) => `${Math.floor(seconds / 60)}:${String(Math.round(seconds % 60)).padStart(2, '0')}`
export const formatWatchTime = (minutes: number) => (Math.abs(minutes) < 60 ? `${formatNumber(minutes)} min` : `${formatNumber(Math.round(minutes / 6) / 10)} h`)
const signed = (n: number) => (n > 0 ? `+${formatNumber(n)}` : formatNumber(n))

export interface MetricDef {
  id: string
  label: string
  value: (metrics: Metrics) => number
  format: (value: number) => string
}

export const metricDefs: MetricDef[] = [
  { id: 'views', label: 'Views', value: (m) => m.views, format: formatNumber },
  { id: 'watch', label: 'Watch time', value: (m) => m.estimatedMinutesWatched, format: formatWatchTime },
  { id: 'duration', label: 'Average view', value: (m) => m.averageViewDurationSeconds, format: formatDuration },
  { id: 'subscribers', label: 'Net subscribers', value: (m) => m.subscribersGained - m.subscribersLost, format: signed },
  { id: 'likes', label: 'Likes', value: (m) => m.likes, format: formatNumber },
  { id: 'comments', label: 'Comments', value: (m) => m.comments, format: formatNumber },
  { id: 'shares', label: 'Shares', value: (m) => m.shares, format: formatNumber },
]

export const ranges = [
  { value: '7', label: '7 days' },
  { value: '28', label: '28 days' },
  { value: '90', label: '90 days' },
  { value: '365', label: '1 year' },
]

/** YouTube reports in Pacific time and needs about two days to settle, exactly as the backend assumes. */
export function latestReportDate(now = new Date()): LocalDate {
  const pacificToday = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Los_Angeles', year: 'numeric', month: '2-digit', day: '2-digit' }).format(now)
  return toDateParam(addDays(fromDateParam(pacificToday)!, -2))
}

export function reportPeriod(days: number, now = new Date()) {
  const endDate = latestReportDate(now)
  return { startDate: toDateParam(addDays(fromDateParam(endDate)!, 1 - days)), endDate }
}

/** Months the coach can report on, newest first, as YYYY-MM. */
export function reportMonths(count: number, now = new Date()) {
  const [year, month] = latestReportDate(now).split('-').map(Number)
  return Array.from({ length: count }, (_, i) => {
    const date = new Date(year, month - 1 - i, 1)
    return {
      value: toDateParam(date).slice(0, 7),
      label: new Intl.DateTimeFormat('en-GB', { month: 'long', year: 'numeric' }).format(date),
    }
  })
}
