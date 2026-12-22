import { cx } from '../../lib/cx'

/**
 * CrewMate's signature: dotted is still loose, solid is settled.
 * Always shown with words, so shape and colour never carry the meaning alone.
 */
export type Mark = 'loose' | 'progress' | 'ready' | 'done' | 'overdue' | 'cancelled'

export function StatusMark({ mark, className }: { mark: Mark; className?: string }) {
  return (
    <svg viewBox="0 0 20 20" aria-hidden="true" data-mark={mark} className={cx('size-[18px] shrink-0', className)}>
      {mark === 'loose' && (
        <circle cx="10" cy="10" r="7.6" fill="none" stroke="var(--color-ink-muted)" strokeWidth="2.2" strokeLinecap="round" strokeDasharray="0.1 4.67" />
      )}
      {mark === 'progress' && (
        <>
          <path d="M10 2.4a7.6 7.6 0 0 0 0 15.2z" fill="var(--color-mustard)" stroke="var(--color-mustard-ink)" strokeWidth="1.8" />
          <path d="M10 2.4a7.6 7.6 0 0 1 0 15.2" fill="none" stroke="var(--color-mustard-ink)" strokeWidth="2.2" strokeLinecap="round" strokeDasharray="0.1 4.67" />
        </>
      )}
      {mark === 'ready' && <circle cx="10" cy="10" r="7.6" fill="var(--color-sage)" stroke="var(--color-sage-ink)" strokeWidth="1.8" />}
      {mark === 'done' && (
        <>
          <circle cx="10" cy="10" r="8.5" fill="var(--color-ink)" />
          <path d="m6.2 10.3 2.6 2.6 5-5.4" fill="none" stroke="#fff" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
        </>
      )}
      {mark === 'overdue' && <path d="M10 2.5 17.5 10 10 17.5 2.5 10z" fill="var(--color-danger-soft)" stroke="var(--color-danger)" strokeWidth="2" strokeLinejoin="round" />}
      {mark === 'cancelled' && (
        <>
          <circle cx="10" cy="10" r="7.6" fill="none" stroke="var(--color-line-strong)" strokeWidth="1.8" />
          <path d="m5 15 10-10" stroke="var(--color-line-strong)" strokeWidth="1.8" />
        </>
      )}
    </svg>
  )
}

export function Status({ mark, label, className }: { mark: Mark; label: string; className?: string }) {
  return (
    <span className={cx('inline-flex items-center gap-1.5 whitespace-nowrap', mark === 'overdue' && 'text-danger', className)}>
      <StatusMark mark={mark} />
      {label}
    </span>
  )
}
