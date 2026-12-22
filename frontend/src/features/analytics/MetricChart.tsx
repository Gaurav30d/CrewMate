import { useEffect, useRef, useState, type KeyboardEvent, type PointerEvent } from 'react'
import { formatLocalDate } from '../../lib/dates'
import type { DailyMetrics } from './api'
import type { MetricDef } from './metrics'

const HEIGHT = 240
const PAD = { top: 16, right: 12, bottom: 28, left: 56 }

/** Rounds up to 1, 2 or 5 times a power of ten, so the axis reads in whole steps. */
function niceStep(range: number, steps: number) {
  const raw = Math.max(range / steps, 1)
  const power = 10 ** Math.floor(Math.log10(raw))
  return [1, 2, 5, 10].map((n) => n * power).find((n) => n >= raw)!
}

export function MetricChart({ points, metric }: { points: DailyMetrics[]; metric: MetricDef }) {
  const frame = useRef<HTMLDivElement>(null)
  const [width, setWidth] = useState(0)
  const [active, setActive] = useState<number | null>(null)
  useEffect(() => {
    if (!frame.current) return
    const observer = new ResizeObserver(([entry]) => setWidth(entry.contentRect.width))
    observer.observe(frame.current)
    return () => observer.disconnect()
  }, [])

  const values = points.map(metric.value)
  const step = niceStep(Math.max(0, ...values) - Math.min(0, ...values), 3)
  const top = Math.max(step, Math.ceil(Math.max(0, ...values) / step) * step)
  const bottom = Math.floor(Math.min(0, ...values) / step) * step
  const ticks = Array.from({ length: Math.round((top - bottom) / step) + 1 }, (_, i) => bottom + i * step)
  const x = (i: number) => PAD.left + (points.length > 1 ? i / (points.length - 1) : 0.5) * (width - PAD.left - PAD.right)
  const y = (v: number) => PAD.top + ((top - v) / (top - bottom)) * (HEIGHT - PAD.top - PAD.bottom)
  const line = values.map((v, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)} ${y(v).toFixed(1)}`).join('')
  const current = active !== null && active < points.length ? active : null

  const move = (event: PointerEvent) => {
    const left = event.currentTarget.getBoundingClientRect().left
    const ratio = (event.clientX - left - PAD.left) / (width - PAD.left - PAD.right)
    setActive(Math.max(0, Math.min(points.length - 1, Math.round(ratio * (points.length - 1)))))
  }
  const key = (event: KeyboardEvent) => {
    const last = points.length - 1
    const next = { ArrowLeft: Math.max(0, (current ?? last + 1) - 1), ArrowRight: Math.min(last, (current ?? -1) + 1), Home: 0, End: last }[event.key]
    if (next === undefined) return
    event.preventDefault()
    setActive(next)
  }

  return (
    <div>
      <div
        ref={frame}
        role="slider"
        tabIndex={0}
        aria-label={`${metric.label} by day. Use the arrow keys to read each day.`}
        aria-valuemin={0}
        aria-valuemax={points.length - 1}
        aria-valuenow={current ?? points.length - 1}
        aria-valuetext={`${formatLocalDate(points[current ?? points.length - 1].date)}: ${metric.format(values[current ?? points.length - 1])}`}
        className="relative touch-pan-y"
        style={{ height: HEIGHT }}
        onPointerMove={move}
        onPointerDown={move}
        onPointerLeave={() => setActive(null)}
        onBlur={() => setActive(null)}
        onKeyDown={key}
      >
        {width > 0 && (
          <svg width={width} height={HEIGHT} aria-hidden="true" className="block text-small">
            {ticks.map((tick) => (
              <g key={tick}>
                <line x1={PAD.left} x2={width - PAD.right} y1={y(tick)} y2={y(tick)} stroke={tick === 0 ? 'var(--color-line-strong)' : 'var(--color-line)'} />
                <text x={PAD.left - 8} y={y(tick) + 4} textAnchor="end" fill="var(--color-ink-muted)">
                  {metric.format(tick)}
                </text>
              </g>
            ))}
            <text x={x(0)} y={HEIGHT - 6} textAnchor={points.length > 1 ? 'start' : 'middle'} fill="var(--color-ink-muted)">
              {formatLocalDate(points[0].date)}
            </text>
            {points.length > 1 && (
              <text x={x(points.length - 1)} y={HEIGHT - 6} textAnchor="end" fill="var(--color-ink-muted)">
                {formatLocalDate(points[points.length - 1].date)}
              </text>
            )}
            <path d={line} fill="none" stroke="var(--color-terracotta)" strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
            {points.length === 1 && <circle cx={x(0)} cy={y(values[0])} r="5" fill="var(--color-terracotta)" />}
            {current !== null && (
              <>
                <line x1={x(current)} x2={x(current)} y1={PAD.top} y2={HEIGHT - PAD.bottom} stroke="var(--color-line-strong)" />
                <circle cx={x(current)} cy={y(values[current])} r="5" fill="var(--color-terracotta)" stroke="var(--color-surface)" strokeWidth="2" />
              </>
            )}
          </svg>
        )}
        {current !== null && (
          <div className="pointer-events-none absolute top-0 rounded-sm bg-ink px-2.5 py-1.5 whitespace-nowrap text-white" style={x(current) > width / 2 ? { right: width - x(current) + 10 } : { left: x(current) + 10 }}>
            <strong className="block font-semibold tabular-nums">{metric.format(values[current])}</strong>
            <span className="text-small">{formatLocalDate(points[current].date)}</span>
          </div>
        )}
      </div>
      <details className="mt-2">
        <summary className="w-fit rounded-sm text-small text-ink-muted">Show as a table</summary>
        <div className="mt-2 max-h-72 overflow-y-auto">
          <table className="w-full max-w-sm text-left">
            <thead>
              <tr className="border-b border-line-strong">
                <th className="py-1.5 font-medium">Day</th>
                <th className="py-1.5 text-right font-medium">{metric.label}</th>
              </tr>
            </thead>
            <tbody>
              {points.map((point, i) => (
                <tr key={point.date} className="border-b border-line">
                  <td className="py-1.5">{formatLocalDate(point.date)}</td>
                  <td className="py-1.5 text-right">{metric.format(values[i])}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </div>
  )
}
