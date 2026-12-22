import { AnimatePresence } from 'motion/react'
import { useState, type FormEvent } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Page, Section } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { FilterTabs } from '../../components/ui/FilterTabs'
import { LoadMore } from '../../components/ui/LoadMore'
import { EmptyState, ErrorState, Skeleton } from '../../components/ui/states'
import { toast, toastError } from '../../components/ui/toast'
import { useNow } from '../../lib/useNow'
import { useEntryTitles } from '../calendar/api'
import { TASK_LIMITS, taskTypes, useCompletedTasks, useOpenTasks, useTaskMutations, type TaskType } from './api'
import { groupTasks } from './grouping'
import { emptyTask, toTaskRequest } from './taskForm'
import { TaskPanel } from './TaskPanel'
import { TaskRow } from './TaskRow'

/** A title is enough. Type and priority are required by the backend, so they start as Other and Medium. */
export function QuickTask({ entryId, taskType = 'OTHER' }: { entryId?: string; taskType?: TaskType }) {
  const { create } = useTaskMutations()
  const [title, setTitle] = useState('')
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    event.stopPropagation()
    if (!title.trim() || create.isPending) return
    try {
      await create.mutateAsync(toTaskRequest({ ...emptyTask, title, taskType, calendarEntryId: entryId ?? '' }))
      setTitle('')
      toast('Task added')
    } catch (error) {
      toastError(error)
    }
  }
  return (
    <form onSubmit={submit} className="flex gap-2">
      <input className="field" aria-label="New task" placeholder="Add a task…" maxLength={TASK_LIMITS.title} value={title} onChange={(e) => setTitle(e.target.value)} />
      <Button type="submit" className="h-11" busy={create.isPending} disabled={!title.trim()}>
        Add
      </Button>
    </form>
  )
}

export default function TasksPage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const now = useNow()
  const completedView = params.get('view') === 'completed'
  const type = taskTypes.find((t) => t.value === params.get('type'))?.value
  const open = useOpenTasks()
  const completed = useCompletedTasks(completedView)
  const query = completedView ? completed : open
  const all = completedView ? (completed.data?.pages.flatMap((page) => page.content) ?? []) : (open.data ?? [])
  const tasks = type ? all.filter((task) => task.taskType === type) : all
  const titles = useEntryTitles(tasks.map((task) => task.calendarEntryId))
  const creating = params.has('new') && !id

  const setParam = (name: string, value: string) => {
    const next = new URLSearchParams(params)
    if (value) next.set(name, value)
    else next.delete(name)
    setParams(next)
  }
  const close = () => {
    const next = new URLSearchParams(params)
    next.delete('new')
    next.delete('entry')
    navigate({ pathname: '/app/tasks', search: next.toString() })
  }
  const row = (task: (typeof tasks)[number]) => (
    <TaskRow key={task.id} task={task} now={now} selected={task.id === id} entryTitle={task.calendarEntryId ? titles.get(task.calendarEntryId) : undefined} />
  )

  return (
    <Page
      title="Tasks"
      actions={
        <Button variant="primary" onClick={() => setParam('new', '1')}>
          New task
        </Button>
      }
      panel={(id || creating) && <TaskPanel key={id ?? 'new'} id={id} entryId={params.get('entry') ?? undefined} onClose={close} />}
    >
      <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
        <FilterTabs label="Show tasks" value={completedView ? 'completed' : 'open'} onValue={(value) => setParam('view', value === 'completed' ? value : '')} options={[{ value: 'open', label: 'Open' }, { value: 'completed', label: 'Completed' }]} />
        {!completedView && (
          <select className="field w-auto" aria-label="Filter by type" value={type ?? ''} onChange={(e) => setParam('type', e.target.value)}>
            <option value="">All types</option>
            {taskTypes.map((t) => (
              <option key={t.value} value={t.value}>
                {t.label}
              </option>
            ))}
          </select>
        )}
      </div>
      {!completedView && <QuickTask taskType={type} />}
      <div className="mt-7">
        {query.isPending ? (
          <Skeleton rows={6} />
        ) : query.isError && !all.length ? (
          <ErrorState error={query.error} what="your tasks" onRetry={() => void query.refetch()} />
        ) : !tasks.length ? (
          type && !completedView ? (
            <EmptyState title="No open tasks of this type" action={<Button onClick={() => setParam('type', '')}>Show all types</Button>} />
          ) : completedView ? (
            <EmptyState title="Nothing completed yet">Finished tasks collect here.</EmptyState>
          ) : (
            <EmptyState title="Nothing to do" note="enjoy it">
              Add the next small step for something you’re making.
            </EmptyState>
          )
        ) : completedView ? (
          <ul>{tasks.map(row)}</ul>
        ) : (
          groupTasks(tasks, now).map((group) => (
            <Section key={group.name} title={group.name} aside={group.tasks.length}>
              <ul>
                <AnimatePresence initial={false}>{group.tasks.map(row)}</AnimatePresence>
              </ul>
            </Section>
          ))
        )}
        {completedView && <LoadMore query={completed} />}
      </div>
    </Page>
  )
}
