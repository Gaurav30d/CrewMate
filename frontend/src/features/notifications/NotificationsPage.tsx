import { Trash2 } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Page } from '../../components/layout/Page'
import { Button, IconButton } from '../../components/ui/Button'
import { LoadMore } from '../../components/ui/LoadMore'
import { EmptyState, ErrorState, Skeleton } from '../../components/ui/states'
import { toastError } from '../../components/ui/toast'
import { cx } from '../../lib/cx'
import { relativeDateTime } from '../../lib/dates'
import { useNotificationMutations, useNotifications, useUnreadCount, type Notification } from './api'

function Row({ note }: { note: Notification }) {
  const { markRead, remove } = useNotificationMutations()
  const read = () => {
    if (!note.read) markRead.mutate(note.id, { onError: toastError })
  }
  const text = (
    <>
      <span className={cx('block', !note.read && 'font-semibold')}>{note.title}</span>
      <span className="block text-ink-muted">{note.message}</span>
      <span className="text-small text-ink-muted">{relativeDateTime(note.createdAt)}</span>
    </>
  )
  return (
    <li className="flex items-start gap-3 border-b border-line py-3">
      <span className={cx('mt-1.5 size-2.5 shrink-0 rounded-full', note.read ? 'bg-transparent' : 'bg-action')}>{!note.read && <span className="sr-only">Unread</span>}</span>
      {note.type === 'TASK_REMINDER' && note.referenceId ? (
        <Link to={`/app/tasks/${note.referenceId}`} onClick={read} className="min-w-0 flex-1 rounded-sm">
          {text}
        </Link>
      ) : (
        <div className="min-w-0 flex-1">{text}</div>
      )}
      {!note.read && (
        <Button size="sm" variant="quiet" busy={markRead.isPending} onClick={read}>
          Mark as read
        </Button>
      )}
      <IconButton label={`Delete notification: ${note.title}`} disabled={remove.isPending} onClick={() => remove.mutate(note.id, { onError: toastError })}>
        <Trash2 />
      </IconButton>
    </li>
  )
}

export default function NotificationsPage() {
  const query = useNotifications()
  const unread = useUnreadCount().data ?? 0
  const { markAllRead } = useNotificationMutations()
  const notes = query.data?.pages.flatMap((page) => page.content) ?? []
  return (
    <Page
      title="Notifications"
      actions={
        unread > 0 && (
          <Button busy={markAllRead.isPending} onClick={() => markAllRead.mutate(undefined, { onError: toastError })}>
            Mark all as read
          </Button>
        )
      }
    >
      {query.isPending ? (
        <Skeleton rows={5} />
      ) : query.isError && !notes.length ? (
        <ErrorState error={query.error} what="your notifications" onRetry={() => void query.refetch()} />
      ) : notes.length ? (
        <ul>
          {notes.map((note) => (
            <Row key={note.id} note={note} />
          ))}
        </ul>
      ) : (
        <EmptyState title="All quiet">Reminders you set on tasks arrive here and by email.</EmptyState>
      )}
      <LoadMore query={query} />
    </Page>
  )
}
