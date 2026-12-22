import type { ReactNode } from 'react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { EmptyState, ErrorState, Skeleton } from '../../components/ui/states'
import { toastError } from '../../components/ui/toast'
import { connectYouTube, type SocialAccount } from './api'
import type { useAccount } from './useAccount'

export function ConnectButton({ label = 'Connect YouTube', size, variant = 'primary' }: { label?: string; size?: 'sm'; variant?: 'primary' | 'secondary' }) {
  const [busy, setBusy] = useState(false)
  return (
    <Button
      variant={variant}
      size={size}
      busy={busy}
      onClick={async () => {
        setBusy(true)
        try {
          await connectYouTube()
        } catch (error) {
          toastError(error)
          setBusy(false)
        }
      }}
    >
      {label}
    </Button>
  )
}

export function AccountSelect({ accounts, account, select }: { accounts: SocialAccount[]; account?: SocialAccount; select: (id: string) => void }) {
  if (accounts.length < 2 || !account) return null
  return (
    <select className="field w-auto" aria-label="Channel" value={account.accountId} onChange={(e) => select(e.target.value)}>
      {accounts.map((a) => (
        <option key={a.accountId} value={a.accountId}>
          {a.externalAccountName}
        </option>
      ))}
    </select>
  )
}

/** Says what is needed instead of showing an example chart as if it were theirs. */
export function AccountGate({ state, purpose, children }: { state: ReturnType<typeof useAccount>; purpose: string; children: (account: SocialAccount) => ReactNode }) {
  const { query, account } = state
  if (query.isPending) return <Skeleton />
  if (query.isError && !account) return <ErrorState error={query.error} what="your connected channel" onRetry={() => void query.refetch()} />
  if (!account) {
    return (
      <EmptyState title="Connect your YouTube channel" action={<ConnectButton />}>
        <p>{purpose} CrewMate gets read-only access. It can’t post, edit or delete anything.</p>
        <p className="mt-2">Not on YouTube? Everything else in CrewMate works without it.</p>
      </EmptyState>
    )
  }
  if (account.connectionStatus !== 'ACTIVE') {
    return (
      <EmptyState title={`${account.externalAccountName} needs to be connected again`} action={<ConnectButton label="Reconnect" />}>
        <p>
          Google ended CrewMate’s access, or it was removed. See{' '}
          <Link to="/app/settings" className="text-link underline">
            Settings
          </Link>
          .
        </p>
      </EmptyState>
    )
  }
  return children(account)
}
