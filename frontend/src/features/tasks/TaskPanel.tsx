import { Trash2 } from 'lucide-react'
import { useMemo, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { ConfirmButton } from '../../components/ui/Dialog'
import { DraftNotice } from '../../components/ui/DraftNotice'
import { Select, TextArea, TextField } from '../../components/ui/Field'
import { SidePanel } from '../../components/ui/SidePanel'
import { ErrorState, FormError, Skeleton } from '../../components/ui/states'
import { toast, toastError } from '../../components/ui/toast'
import { addDays, endOfDay, formatDateTime, startOfDay } from '../../lib/dates'
import { useDraft } from '../../lib/drafts'
import { useEntries, useEntry } from '../calendar/api'
import { TASK_LIMITS, taskPriorities, taskStatuses, taskTypes, useTask, useTaskMutations, type Task } from './api'
import { emptyTask, toTaskForm, toTaskRequest, validateTask } from './taskForm'

function EntrySelect({ value, onValue }: { value: string; onValue: (value: string) => void }) {
  const range = useMemo(() => [addDays(startOfDay(new Date()), -14), endOfDay(addDays(new Date(), 90))] as const, [])
  const entries = useEntries(...range).data ?? []
  // The linked entry may fall outside the range offered here.
  const linked = useEntry(value || undefined).data
  const options = linked && !entries.some((e) => e.id === linked.id) ? [linked, ...entries] : entries
  return (
    <Select
      label="For content"
      optional
      value={value}
      onValue={onValue}
      hint={value && <Link className="text-link underline" to={`/app/calendar/${value}`}>Open in calendar</Link>}
      options={[
        { value: '', label: 'Not linked' },
        ...(value && !options.some((e) => e.id === value) ? [{ value, label: 'Linked content' }] : []),
        ...options.filter((e) => e.status !== 'CANCELLED' || e.id === value).map((e) => ({ value: e.id, label: `${e.title} (${formatDateTime(e.scheduledAt)})` })),
      ]}
    />
  )
}

function TaskForm({ task, entryId, onDone }: { task?: Task; entryId?: string; onDone: () => void }) {
  const saved = useMemo(() => (task ? toTaskForm(task) : { ...emptyTask, calendarEntryId: entryId ?? '' }), [task, entryId])
  const draft = useDraft(`task.${task?.id ?? 'new'}`, saved)
  const { value, update: set } = draft
  const { create, update, remove } = useTaskMutations()
  const [touched, setTouched] = useState(false)
  const errors = validateTask(value)
  const mutation = task ? update : create

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setTouched(true)
    if (Object.keys(errors).length) return
    const body = toTaskRequest(value, task)
    try {
      if (task) await update.mutateAsync({ id: task.id, body })
      else await create.mutateAsync(body)
      draft.reset()
      toast(task ? 'Task saved' : 'Task added')
      onDone()
    } catch {
      // Shown in the form.
    }
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      <DraftNotice show={draft.restored} onDiscard={() => draft.reset()} />
      <FormError error={mutation.error} />
      <TextField label="Title" required maxLength={TASK_LIMITS.title} limit={TASK_LIMITS.title} value={value.title} onValue={(title) => set({ title })} error={touched ? errors.title : null} autoFocus={!task} />
      <div className="grid grid-cols-2 gap-4">
        <Select label="Type" value={value.taskType} onValue={(taskType) => set({ taskType })} options={taskTypes} />
        <Select label="Priority" value={value.priority} onValue={(priority) => set({ priority })} options={taskPriorities} />
      </div>
      <Select label="Status" value={value.status} onValue={(status) => set({ status })} options={taskStatuses} />
      <TextField label="Due" optional type="datetime-local" value={value.dueAt} onValue={(dueAt) => set({ dueAt })} />
      <TextField label="Remind me" optional type="datetime-local" max={value.dueAt || undefined} value={value.reminderAt} onValue={(reminderAt) => set({ reminderAt })} error={errors.reminderAt} hint="You get a notification here and an email." />
      <EntrySelect value={value.calendarEntryId} onValue={(calendarEntryId) => set({ calendarEntryId })} />
      <TextArea label="Notes" optional maxLength={TASK_LIMITS.description} limit={TASK_LIMITS.description} value={value.description} onValue={(description) => set({ description })} />
      <div className="flex flex-wrap gap-2">
        <Button type="submit" variant="primary" busy={mutation.isPending} disabled={!!task && !draft.dirty}>
          {task ? 'Save changes' : 'Add task'}
        </Button>
        {task && (
          <ConfirmButton
            trigger={(open) => (
              <Button variant="quiet" className="text-danger" onClick={open}>
                <Trash2 /> Delete
              </Button>
            )}
            title="Delete this task?"
            description={`“${task.title}” and its reminder will be removed for good.`}
            confirmLabel="Delete task"
            onConfirm={async () => {
              try {
                await remove.mutateAsync(task.id)
              } catch (error) {
                toastError(error)
                throw error
              }
              draft.reset()
              toast('Task deleted')
              onDone()
            }}
          />
        )}
      </div>
    </form>
  )
}

export function TaskPanel({ id, entryId, onClose }: { id?: string; entryId?: string; onClose: () => void }) {
  const { data, error, refetch } = useTask(id)
  return (
    <SidePanel title={id ? 'Task' : 'New task'} onClose={onClose}>
      {!id ? (
        <TaskForm entryId={entryId} onDone={onClose} />
      ) : data ? (
        <TaskForm key={data.updatedAt} task={data} onDone={onClose} />
      ) : error ? (
        <ErrorState error={error} what="this task" onRetry={() => void refetch()} />
      ) : (
        <Skeleton />
      )}
    </SidePanel>
  )
}
