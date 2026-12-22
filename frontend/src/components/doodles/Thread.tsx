import { cx } from '../../lib/cx'

/** The dotted path. `running` makes it travel, for work whose length is unknown. */
export function Thread({ className, running }: { className?: string; running?: boolean }) {
  return (
    <svg viewBox="0 0 200 32" fill="none" aria-hidden="true" className={cx('block h-auto', className)}>
      <path
        d="M3 18C22 2 34 2 50 16s30 14 48 0 30-14 47 0 32 12 52-3"
        stroke="currentColor"
        strokeWidth="3.4"
        strokeLinecap="round"
        strokeDasharray="0.1 9"
        className={running ? 'animate-thread' : undefined}
      />
    </svg>
  )
}
