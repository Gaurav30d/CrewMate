import { useMemo } from 'react'
import { Link } from 'react-router-dom'
import { Page, Section } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { ErrorState, Skeleton } from '../../components/ui/states'
import { StatusMark } from '../../components/ui/StatusMark'
import { toast, toastError } from '../../components/ui/toast'
import { cx } from '../../lib/cx'
import { addDays, endOfDay, formatDay, formatLongDate, formatTime, relativeDateTime, relativeDay, sameDay, startOfWeek, toDateParam } from '../../lib/dates'
import { useSession } from '../../lib/session'
import { useNow } from '../../lib/useNow'
import { entryMark, useEntries, useEntryMutations, useEntryTitles, usePassedEntries, type Entry } from '../calendar/api'
import { useRecentIdeas } from '../ideas/api'
import { QuickCapture } from '../ideas/IdeaVaultPage'
import { useUnread } from '../notifications/api'
import { useProfile } from '../profile/api'
import { isOverdue, useOpenTasks } from '../tasks/api'
import { TaskRow } from '../tasks/TaskRow'
import { inProduction, summary, todayItems } from './today'

const greeting = (hour: number) => (hour < 5 ? 'Still up' : hour < 12 ? 'Good morning' : hour < 18 ? 'Good afternoon' : 'Good evening')
const more = 'text-link hover:underline underline-offset-4'

function EntryLine({ entry, now, time, aside }: { entry: Entry; now: Date; time?: string; aside?: React.ReactNode }) {
  const { mark, label } = entryMark(entry, now)
  return (
    <li className="flex items-start gap-1 border-b border-line py-1.5">
      {time && <time className="w-12 shrink-0 pt-[7px] text-ink-muted pointer-coarse:pt-3">{time}</time>}
      <span className="grid size-9 shrink-0 place-items-center pointer-coarse:size-11">
        <StatusMark mark={mark} />
      </span>
      <Link to={`/app/calendar/${entry.id}`} className="min-w-0 flex-1 rounded-sm py-[7px] pointer-coarse:py-2.5">
        <span className="block font-medium break-words">{entry.title}</span>
        <span className="block text-small text-ink-muted">{[label, entry.platform, !time && relativeDateTime(entry.scheduledAt, now)].filter(Boolean).join(' · ')}</span>
      </Link>
      {aside && <span className="shrink-0 pt-1">{aside}</span>}
    </li>
  )
}

export default function OverviewPage() {
  const now = useNow()
  const { user } = useSession()
  const profile = useProfile()
  const openTasks = useOpenTasks()
  const today = toDateParam(now)
  const [monday, until] = useMemo(() => {
    const start = startOfWeek(new Date(`${today}T00:00`))
    return [start, endOfDay(addDays(new Date(`${today}T00:00`), 14))] as const
  }, [today])
  const entriesQuery = useEntries(monday, until)
  const passed = usePassedEntries(now)
  const ideas = useRecentIdeas(5)
  const unread = useUnread(3)
  const { setStatus } = useEntryMutations()

  const tasks = openTasks.data ?? []
  const entries = entriesQuery.data ?? []
  const overdue = tasks.filter((task) => isOverdue(task, now))
  const items = todayItems(tasks, entries, now)
  const tasksToday = items.filter((item) => item.kind === 'task').length
  const production = inProduction(entries, tasks, now)
  const titles = useEntryTitles([...overdue, ...tasks.filter((t) => t.dueAt && sameDay(new Date(t.dueAt), now))].map((t) => t.calendarEntryId))
  const week = Array.from({ length: 7 }, (_, i) => addDays(monday, i))
  const weekEntries = entries.filter((entry) => new Date(entry.scheduledAt) <= endOfDay(week[6]) && entry.status !== 'CANCELLED')
  const count = (status: Entry['status']) => weekEntries.filter((entry) => entry.status === status).length
  const passedEntries = passed.data ?? []
  const brandNew = openTasks.isSuccess && entriesQuery.isSuccess && ideas.isSuccess && passed.isSuccess && !tasks.length && !entries.length && !passedEntries.length && !ideas.data.content.length

  const publish = async (entry: Entry) => {
    try {
      await setStatus.mutateAsync({ id: entry.id, status: 'PUBLISHED' })
      toast('Marked as published', { label: 'Undo', run: () => void setStatus.mutateAsync({ id: entry.id, status: entry.status }).catch(toastError) })
    } catch (error) {
      toastError(error)
    }
  }

  const name = user?.name.split(' ')[0]
  return (
    <Page
      title="Overview"
      heading={`${greeting(now.getHours())}, ${name}`}
      width="wide"
      intro={
        <>
          {formatLongDate(now)}. {openTasks.isSuccess && !brandNew && summary(tasksToday, overdue.length, tasks.length)}
        </>
      }
      actions={
        <>
          <Button asChild>
            <Link to="/app/tasks?new=1">New task</Link>
          </Button>
          <Button asChild>
            <Link to="/app/calendar?new=1">Schedule content</Link>
          </Button>
        </>
      }
    >
      {brandNew ? (
        <div className="max-w-xl py-6">
          <p className="mb-1 font-hand text-2xl text-link">start here</p>
          <h2 className="text-title">Write down your first idea</h2>
          <p className="mt-1 mb-5 text-ink-muted">One line is enough. Everything else in CrewMate grows from it.</p>
          <QuickCapture />
          {profile.data === null && (
            <p className="mt-6 text-ink-muted">
              Want suggestions that sound like you?{' '}
              <Link to="/app/profile" className="text-link underline underline-offset-4">
                Tell CrewMate how you create
              </Link>
              . You can do it later.
            </p>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-[minmax(0,1fr)] gap-x-14 gap-y-9 xl:grid-cols-[minmax(0,1.5fr)_minmax(0,1fr)]">
          <div>
            {(overdue.length > 0 || passedEntries.length > 0) && (
              <Section title="Needs attention">
                <ul>
                  {overdue.slice(0, 4).map((task) => (
                    <TaskRow key={task.id} task={task} now={now} entryTitle={titles.get(task.calendarEntryId ?? '')} />
                  ))}
                  {passedEntries.slice(0, 3).map((entry) => (
                    <EntryLine
                      key={entry.id}
                      entry={entry}
                      now={now}
                      aside={
                        <Button size="sm" busy={setStatus.isPending && setStatus.variables?.id === entry.id} onClick={() => void publish(entry)}>
                          Mark as published
                        </Button>
                      }
                    />
                  ))}
                </ul>
                {(overdue.length > 4 || passedEntries.length > 3) && (
                  <p className="mt-2 flex gap-5">
                    {overdue.length > 4 && <Link className={more} to="/app/tasks">All {overdue.length} overdue tasks</Link>}
                    {passedEntries.length > 3 && <Link className={more} to="/app/calendar">{passedEntries.length} slots passed, open calendar</Link>}
                  </p>
                )}
              </Section>
            )}
            <Section title="Today" aside={<Link className={more} to="/app/calendar?view=day">Open day view</Link>}>
              {openTasks.isError && <ErrorState error={openTasks.error} what="your tasks" onRetry={() => void openTasks.refetch()} />}
              {entriesQuery.isError && <ErrorState error={entriesQuery.error} what="your calendar" onRetry={() => void entriesQuery.refetch()} />}
              {openTasks.isPending || entriesQuery.isPending ? (
                <Skeleton rows={3} />
              ) : items.length ? (
                <ul>
                  {items.map((item) =>
                    item.kind === 'task' ? (
                      <TaskRow key={item.task.id} task={item.task} now={now} time={formatTime(item.at)} entryTitle={titles.get(item.task.calendarEntryId ?? '')} />
                    ) : (
                      <EntryLine key={item.entry.id} entry={item.entry} now={now} time={formatTime(item.at)} />
                    ),
                  )}
                </ul>
              ) : (
                !openTasks.isError && !entriesQuery.isError && <p className="py-4 text-ink-muted">Nothing else is planned for today.</p>
              )}
            </Section>
            <Section title="In production" aside="Next 14 days">
              {entriesQuery.isPending ? (
                <Skeleton rows={2} />
              ) : production.length ? (
                <ul>
                  {production.slice(0, 6).map(({ entry, openTasks: open }) => (
                    <EntryLine key={entry.id} entry={entry} now={now} aside={<span className="block pt-1.5 text-small text-ink-muted">{open ? `${open} open ${open === 1 ? 'task' : 'tasks'}` : 'No open tasks'}</span>} />
                  ))}
                </ul>
              ) : (
                <p className="py-4 text-ink-muted">
                  Nothing on the way. <Link className={more} to="/app/calendar?new=1">Schedule something</Link>
                </p>
              )}
            </Section>
          </div>
          <div>
            <Section title="This week" aside={weekEntries.length ? `${count('PLANNED')} planned, ${count('READY')} ready, ${count('PUBLISHED')} published` : undefined}>
              <ul>
                {week.map((day) => {
                  const list = weekEntries.filter((entry) => sameDay(new Date(entry.scheduledAt), day))
                  return (
                    <li key={day.getTime()} className={cx('-mx-2 flex gap-3 border-b border-line px-2 py-2', sameDay(day, now) && 'rounded-sm bg-mustard-soft')}>
                      <Link to={`/app/calendar?view=day&date=${toDateParam(day)}`} className={cx('w-14 shrink-0 hover:underline', sameDay(day, now) ? 'font-semibold' : 'text-ink-muted')}>
                        {formatDay(day)}
                      </Link>
                      <ul className="min-w-0 flex-1">
                        {list.map((entry) => {
                          const { mark, label } = entryMark(entry, now)
                          return (
                            <li key={entry.id}>
                              <Link to={`/app/calendar/${entry.id}`} className="flex items-center gap-2 rounded-sm hover:underline">
                                <span className="min-w-0 flex-1 truncate">{entry.title}</span>
                                <span className="sr-only">{label}</span>
                                <StatusMark mark={mark} />
                              </Link>
                            </li>
                          )
                        })}
                      </ul>
                    </li>
                  )
                })}
              </ul>
            </Section>
            {!!unread.data?.length && (
              <Section title="New for you" aside={<Link className={more} to="/app/notifications">All notifications</Link>}>
                <ul>
                  {unread.data.map((note) => (
                    <li key={note.id} className="border-b border-line py-2.5">
                      <Link to={note.type === 'TASK_REMINDER' && note.referenceId ? `/app/tasks/${note.referenceId}` : '/app/notifications'} className="block">
                        <span className="block font-medium">{note.title}</span>
                        <span className="line-clamp-2 text-ink-muted">{note.message}</span>
                      </Link>
                    </li>
                  ))}
                </ul>
              </Section>
            )}
            <Section title="Recent ideas" aside={<Link className={more} to="/app/ideas">All ideas</Link>}>
              {ideas.isError ? (
                <ErrorState error={ideas.error} what="your ideas" onRetry={() => void ideas.refetch()} />
              ) : (
                <ul className="mb-3">
                  {ideas.data?.content.map((idea) => (
                    <li key={idea.id} className="border-b border-line">
                      <Link to={`/app/ideas/${idea.id}`} className="flex justify-between gap-4 py-2.5 hover:underline">
                        <span className="min-w-0 truncate">{idea.title}</span>
                        <span className="shrink-0 text-small text-ink-muted">{relativeDay(idea.createdAt, now)}</span>
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
              <QuickCapture />
            </Section>
          </div>
        </div>
      )}
    </Page>
  )
}
