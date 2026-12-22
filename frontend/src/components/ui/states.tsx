import type { ReactNode } from 'react'
import { errorMessage, toApiError } from '../../lib/apiError'
import { cx } from '../../lib/cx'
import { Thread } from '../doodles/Thread'
import { Button } from './Button'

export function EmptyState({ title, children, action, note }: { title: string; children?: ReactNode; action?: ReactNode; note?: string }) {
  return (
    <div className="flex flex-col items-start gap-3 py-10">
      <div className="relative">
        <Thread className="w-40 text-line-strong" />
        {note && <span className="absolute top-1 left-full ml-3 w-max max-w-48 font-hand text-xl leading-tight text-link max-sm:static max-sm:ml-0 max-sm:block">{note}</span>}
      </div>
      <h2 className="text-section">{title}</h2>
      {children && <div className="max-w-prose text-ink-muted">{children}</div>}
      {action}
    </div>
  )
}

/** Fails in place, so the rest of the page keeps working. */
export function ErrorState({ error, onRetry, what }: { error: unknown; onRetry?: () => void; what: string }) {
  // An ended session is handled by the sign-in dialog; repeating it here would be noise.
  if (toApiError(error).status === 401) return <p className="py-6 text-ink-muted">Sign in again to see {what}.</p>
  return (
    <div role="alert" className="my-3 flex flex-wrap items-center gap-x-4 gap-y-2 rounded-md bg-danger-soft px-4 py-3">
      <p className="min-w-0 flex-1 basis-60">
        <strong className="font-semibold">Couldn’t load {what}.</strong> {errorMessage(error)}
      </p>
      {onRetry && (
        <Button size="sm" onClick={onRetry}>
          Try again
        </Button>
      )}
    </div>
  )
}

export function FormError({ error }: { error: unknown }) {
  if (!error) return null
  return (
    <p role="alert" className="rounded-md bg-danger-soft px-3 py-2.5 text-danger">
      {errorMessage(error)}
    </p>
  )
}

/** Appears after 200 ms, so quick loads don't flash. */
export function Skeleton({ rows = 4, className }: { rows?: number; className?: string }) {
  return (
    <div role="status" className={cx('animate-[fade_200ms_200ms_both]', className)}>
      <span className="sr-only">Loading</span>
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="flex items-center gap-3 border-b border-line py-3.5">
          <span className="size-[18px] rounded-full bg-sunk" />
          <span className="h-3.5 rounded-sm bg-sunk" style={{ width: `${62 - ((i * 17) % 34)}%` }} />
        </div>
      ))}
    </div>
  )
}

/** The only way to show something the backend can't do yet. It never looks usable. */
export function PendingFeature({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="rounded-md border border-dashed border-line-strong px-4 py-3">
      <p className="font-medium">
        {title} <span className="font-normal text-ink-muted">· Not available yet</span>
      </p>
      <p className="mt-0.5 text-ink-muted">{children}</p>
    </div>
  )
}
