import { describe, expect, it } from 'vitest'
import { formatDuration, latestReportDate, reportMonths, reportPeriod } from './metrics'

describe('report dates', () => {
  it('uses the Pacific day and leaves YouTube two days to settle', () => {
    // 06:00 UTC on the 22nd is still the 21st in California.
    expect(latestReportDate(new Date('2026-12-22T06:00:00Z'))).toBe('2026-12-19')
    expect(latestReportDate(new Date('2026-12-22T18:00:00Z'))).toBe('2026-12-20')
  })
  it('counts both ends, so a year never passes the 365-day limit', () => {
    const { startDate, endDate } = reportPeriod(365, new Date('2026-12-22T18:00:00Z'))
    expect((Date.parse(endDate) - Date.parse(startDate)) / 86_400_000 + 1).toBe(365)
  })
  it('does not offer a month that has no figures yet', () => {
    expect(reportMonths(2, new Date('2027-01-02T18:00:00Z')).map((m) => m.value)).toEqual(['2026-12', '2026-11'])
  })
  it('writes durations as minutes and seconds', () => expect(formatDuration(65)).toBe('1:05'))
})
