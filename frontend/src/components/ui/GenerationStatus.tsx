import type { ApiError } from '../../lib/apiError'
import { useNow } from '../../lib/useNow'
import { Thread } from '../doodles/Thread'
import { Button } from './Button'

/** Elapsed time, not a percentage: the API reports no progress. */
export function GenerationStatus({ running, startedAt, error, stop, doing }: { running: boolean; startedAt: number; error: ApiError | null; stop: () => void; doing: string }) {
  const now = useNow(1000)
  if (running) {
    const seconds = Math.max(0, Math.round((now.getTime() - startedAt) / 1000))
    return (
      <div className="mb-6 rounded-md bg-paper p-5">
        <Thread running className="mb-3 w-44 text-terracotta" />
        <p role="status" className="font-medium">
          {doing}
        </p>
        <p className="text-ink-muted">
          <span aria-hidden="true">{seconds} s. </span>
          {seconds < 45 ? 'This can take up to a minute. You can use other pages meanwhile.' : 'Taking longer than usual, but still going.'}
        </p>
        <Button size="sm" className="mt-3" onClick={stop}>
          Stop waiting
        </Button>
      </div>
    )
  }
  if (error) {
    return (
      <div role="alert" className="mb-6 rounded-md bg-danger-soft p-4">
        <p className="font-medium">That didn’t work</p>
        <p>{error.message}</p>
        <p className="mt-1 text-ink-muted">Everything you entered is still here, so you can try again.</p>
      </div>
    )
  }
  return null
}
