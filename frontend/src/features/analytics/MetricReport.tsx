import { useState } from 'react'
import { cx } from '../../lib/cx'
import type { DailyMetrics, Metrics } from './api'
import { MetricChart } from './MetricChart'
import { metricDefs } from './metrics'

/** Totals double as the switch for the chart: one chart, one measure at a time. */
export function MetricReport({ summary, daily }: { summary: Metrics; daily: DailyMetrics[] }) {
  const [metricId, setMetricId] = useState('views')
  const metric = metricDefs.find((m) => m.id === metricId)!
  return (
    <>
      <div role="group" aria-label="Measure shown in the chart" className="mb-5 flex gap-1 overflow-x-auto border-b border-line">
        {metricDefs.map((m) => (
          <button key={m.id} type="button" aria-pressed={m.id === metricId} onClick={() => setMetricId(m.id)} className={cx('-mb-px shrink-0 border-b-2 px-3 py-2 text-left first:pl-0', m.id === metricId ? 'border-terracotta' : 'border-transparent text-ink-muted hover:text-ink')}>
            <span className="block text-small">{m.label}</span>
            <span className="block font-display text-xl font-semibold text-ink">{m.format(m.value(summary))}</span>
          </button>
        ))}
      </div>
      {daily.length ? <MetricChart points={daily} metric={metric} /> : <p className="py-6 text-ink-muted">YouTube has no daily figures for this period.</p>}
    </>
  )
}
