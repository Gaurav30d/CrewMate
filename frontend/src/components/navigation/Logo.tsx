import { cx } from '../../lib/cx'

export function Logo({ compact, className }: { compact?: boolean; className?: string }) {
  return (
    <span className={cx('inline-flex items-center gap-2.5 font-display text-xl font-semibold tracking-tight', className)}>
      <svg viewBox="0 0 32 32" className="size-7 shrink-0" aria-hidden="true">
        <path d="M3 5h20l6 6v16H3z" fill="var(--color-mustard)" />
        <path d="M8 20c3-7 6-7 8-3s5 3 8-3" fill="none" stroke="var(--color-ink)" strokeWidth="3" strokeLinecap="round" strokeDasharray="0.1 4.6" />
      </svg>
      <span className={compact ? 'sr-only' : undefined}>CrewMate</span>
    </span>
  )
}
