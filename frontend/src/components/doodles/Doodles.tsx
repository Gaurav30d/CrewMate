import { cx } from '../../lib/cx'

/** Hand-drawn arrow. Points right by default; rotate it with a class. */
export const Arrow = ({ className }: { className?: string }) => (
  <svg viewBox="0 0 90 50" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className={cx('h-auto w-16', className)}>
    <path d="M4 10c18 26 44 32 76 24" />
    <path d="M66 22c5 5 9 8 15 12-6 3-11 7-15 12" />
  </svg>
)

/** Loose pen circle, for ringing the thing that matters. */
export const Ring = ({ className }: { className?: string }) => (
  <svg viewBox="0 0 200 80" preserveAspectRatio="none" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" aria-hidden="true" className={className}>
    <path vectorEffect="non-scaling-stroke" d="M58 9C18 13 3 28 5 44c3 22 46 31 98 30 58-1 93-15 92-37C194 14 146 3 92 6 66 7 44 12 31 20" />
  </svg>
)
