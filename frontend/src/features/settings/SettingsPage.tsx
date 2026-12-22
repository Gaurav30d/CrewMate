import { ExternalLink } from 'lucide-react'
import { useEffect } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { Page, Section } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { ConfirmButton } from '../../components/ui/Dialog'
import { ErrorState, PendingFeature, Skeleton } from '../../components/ui/states'
import { Status } from '../../components/ui/StatusMark'
import { toast, toastError } from '../../components/ui/toast'
import { formatDate } from '../../lib/dates'
import { useSession } from '../../lib/session'
import { ConnectButton } from '../analytics/AccountGate'
import { useAccounts, useRefreshAccount, type SocialAccount } from '../analytics/api'
import { signOut } from '../auth/api'

const statuses: Record<SocialAccount['connectionStatus'], { mark: 'ready' | 'overdue' | 'cancelled'; label: string }> = {
  ACTIVE: { mark: 'ready', label: 'Connected' },
  NEEDS_REAUTH: { mark: 'overdue', label: 'Needs to be connected again' },
  REVOKED: { mark: 'overdue', label: 'Access was removed' },
  DISCONNECTED: { mark: 'cancelled', label: 'Disconnected' },
}

/** The backend sends the browser back here with only one of these words in the address. */
const results: Record<string, { ok: boolean; text: string }> = {
  connected: { ok: true, text: 'Your YouTube channel is connected.' },
  denied: { ok: false, text: 'You didn’t give access on Google’s page, so nothing was connected.' },
  failed: { ok: false, text: 'YouTube couldn’t be connected. The link may have expired, or that Google account may have no channel. Try again.' },
}

function Connections() {
  const accounts = useAccounts()
  const refresh = useRefreshAccount()
  const client = useQueryClient()
  const [params, setParams] = useSearchParams()
  const result = results[params.get('youtube') ?? '']
  const connected = result?.ok
  useEffect(() => {
    if (connected) void client.invalidateQueries({ queryKey: ['accounts'] })
  }, [connected, client])

  return (
    <Section title="Connected channels">
      {result && (
        <div role="status" className={`mt-4 flex items-center justify-between gap-3 rounded-md px-4 py-2 ${result.ok ? 'bg-sage-soft' : 'bg-danger-soft'}`}>
          <p>{result.text}</p>
          <Button size="sm" variant="quiet" onClick={() => setParams({}, { replace: true })}>
            Dismiss
          </Button>
        </div>
      )}
      {accounts.isPending ? (
        <Skeleton rows={1} />
      ) : accounts.isError && !accounts.data ? (
        <ErrorState error={accounts.error} what="your channels" onRetry={() => void accounts.refetch()} />
      ) : accounts.data?.length ? (
        <ul>
          {accounts.data.map((account) => (
            <li key={account.accountId} className="flex flex-wrap items-center justify-between gap-3 border-b border-line py-4">
              <div>
                <p className="font-medium">
                  {account.externalAccountUrl ? (
                    <a href={account.externalAccountUrl} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1.5 hover:underline">
                      {account.externalAccountName} <ExternalLink className="size-3.5" aria-hidden="true" />
                    </a>
                  ) : (
                    account.externalAccountName
                  )}
                </p>
                <p className="text-small text-ink-muted">YouTube, added {formatDate(account.createdAt)}</p>
                <Status {...statuses[account.connectionStatus]} className="mt-1 text-small" />
              </div>
              {account.connectionStatus === 'ACTIVE' ? (
                <Button size="sm" busy={refresh.isPending && refresh.variables === account.accountId} onClick={() => refresh.mutate(account.accountId, { onSuccess: () => toast('Channel details updated'), onError: toastError })}>
                  Update details
                </Button>
              ) : (
                <ConnectButton size="sm" label="Reconnect" />
              )}
            </li>
          ))}
        </ul>
      ) : (
        <p className="py-4 text-ink-muted">No channel connected. Analytics, the Performance Coach and channel-based traits need one. Everything else works without it.</p>
      )}
      {accounts.data && (
        <div className="mt-4">
          <ConnectButton label={accounts.data.length ? 'Connect another channel' : 'Connect YouTube'} variant={accounts.data.length ? 'secondary' : 'primary'} />
          <p className="mt-2 text-small text-ink-muted">
            Read-only. To remove CrewMate’s access, use{' '}
            <a href="https://myaccount.google.com/connections" target="_blank" rel="noreferrer" className="text-link underline">
              your Google Account
            </a>
            .
          </p>
        </div>
      )}
    </Section>
  )
}

export default function SettingsPage() {
  const { user } = useSession()
  const navigate = useNavigate()
  return (
    <Page title="Settings" width="read">
      <Connections />
      <Section title="Account">
        <dl className="grid grid-cols-[6rem_1fr] gap-y-2 py-4">
          <dt className="text-ink-muted">Name</dt>
          <dd className="break-words">{user?.name}</dd>
          <dt className="text-ink-muted">Email</dt>
          <dd className="break-words">{user?.email}</dd>
        </dl>
        <div className="grid gap-3">
          <PendingFeature title="Change name, email or password">CrewMate can’t change these after sign-up.</PendingFeature>
          <PendingFeature title="Notification choices">Task reminders always arrive here and by email. To avoid one, leave the reminder empty.</PendingFeature>
          <PendingFeature title="Delete account">You can delete ideas, tasks, entries and library items one at a time.</PendingFeature>
        </div>
      </Section>
      <Section title="This browser">
        <p className="py-4 text-ink-muted">You stay signed in for 15 minutes at a time, until you close this tab. Unsaved drafts and AI results are kept only in this browser, and signing out removes them.</p>
        <ConfirmButton
          trigger={(open) => <Button onClick={open}>Sign out</Button>}
          title="Sign out?"
          description="Saved work is safe. Unsaved drafts and AI results you haven’t kept will be removed from this browser."
          confirmLabel="Sign out"
          onConfirm={async () => {
            signOut()
            navigate('/login', { replace: true })
          }}
        />
      </Section>
    </Page>
  )
}
