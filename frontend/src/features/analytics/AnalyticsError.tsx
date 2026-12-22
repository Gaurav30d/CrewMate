import { ErrorState } from '../../components/ui/states'
import { toApiError } from '../../lib/apiError'
import { ConnectButton } from './AccountGate'

/** 409 is the backend's way of saying that Google access has ended. */
export function AnalyticsError({ error, what, onRetry }: { error: unknown; what: string; onRetry: () => void }) {
  if (toApiError(error).status !== 409) return <ErrorState error={error} what={what} onRetry={onRetry} />
  return (
    <div role="alert" className="my-3 flex flex-wrap items-center justify-between gap-3 rounded-md bg-mustard-soft px-4 py-3">
      <p>{toApiError(error).message}</p>
      <ConnectButton label="Reconnect" size="sm" />
    </div>
  )
}
