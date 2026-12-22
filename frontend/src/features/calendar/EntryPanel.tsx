import { Trash2 } from 'lucide-react'
import { useMemo, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { ConfirmButton } from '../../components/ui/Dialog'
import { DraftNotice } from '../../components/ui/DraftNotice'
import { Select, TextArea, TextField } from '../../components/ui/Field'
import { SidePanel } from '../../components/ui/SidePanel'
import { ErrorState, FormError, Skeleton } from '../../components/ui/states'
import { Status } from '../../components/ui/StatusMark'
import { toast, toastError } from '../../components/ui/toast'
import { toLocalInput } from '../../lib/dates'
import { useDraft } from '../../lib/drafts'
import { useNow } from '../../lib/useNow'
import { useIdea, useRecentIdeas } from '../ideas/api'
import { contentTypeLabel, itemPath, useLibraryItem, useLibraryOptions } from '../library/api'
import { useOpenTasks } from '../tasks/api'
import { TaskRow } from '../tasks/TaskRow'
import { QuickTask } from '../tasks/TasksPage'
import { ENTRY_LIMITS, entryMark, entryStatuses, slotPassed, useEntry, useEntryMutations, type CalendarStatus, type Entry } from './api'
import { entryFormToRequest, toEntryForm, validateEntry, type EntryFormValue } from './entryForm'

function LinkedContent({ value, onChange }: { value: EntryFormValue; onChange: (patch: Partial<EntryFormValue>) => void }) {
  const ideas = useRecentIdeas(100).data?.content ?? []
  const items = useLibraryOptions().data ?? []
  const idea = useIdea(value.ideaId).data
  const item = useLibraryItem(value.libraryItemId).data
  // Keep a linked record selectable even when it is older than the options loaded here.
  const withLinked = <T extends { id: string }>(list: T[], linked?: T) => (linked && !list.some((x) => x.id === linked.id) ? [linked, ...list] : list)
  return (
    <>
      <Select
        label="Idea"
        optional
        value={value.ideaId}
        onValue={(ideaId) => onChange({ ideaId })}
        hint={idea && <Link className="text-link underline" to={`/app/ideas/${idea.id}`}>Open idea</Link>}
        options={[{ value: '', label: 'Not linked' }, ...(value.ideaId && !idea ? [{ value: value.ideaId, label: 'Linked idea' }] : []), ...withLinked(ideas, idea).filter((i) => idea || i.id !== value.ideaId).map((i) => ({ value: i.id, label: i.title }))]}
      />
      <Select
        label="From the library"
        optional
        value={value.libraryItemId}
        onValue={(libraryItemId) => onChange({ libraryItemId })}
        hint={item && <Link className="text-link underline" to={itemPath(item)}>Open {contentTypeLabel[item.contentType].toLowerCase()}</Link>}
        options={[{ value: '', label: 'Not linked' }, ...(value.libraryItemId && !item ? [{ value: value.libraryItemId, label: 'Linked item' }] : []), ...withLinked(items, item).filter((i) => item || i.id !== value.libraryItemId).map((i) => ({ value: i.id, label: `${i.title} (${contentTypeLabel[i.contentType]})` }))]}
      />
    </>
  )
}

function EntryTasks({ entryId }: { entryId: string }) {
  const now = useNow()
  const tasks = (useOpenTasks().data ?? []).filter((task) => task.calendarEntryId === entryId)
  return (
    <section className="mt-7 border-t border-line pt-5">
      <h3 className="mb-2 text-section">Open tasks</h3>
      <ul className="mb-3">
        {tasks.map((task) => (
          <TaskRow key={task.id} task={task} now={now} />
        ))}
      </ul>
      {!tasks.length && <p className="mb-3 text-ink-muted">No open tasks. What’s the next step?</p>}
      <QuickTask entryId={entryId} />
    </section>
  )
}

function NextStep({ entry }: { entry: Entry }) {
  const now = useNow()
  const { setStatus } = useEntryMutations()
  const change = async (status: CalendarStatus, message: string) => {
    try {
      await setStatus.mutateAsync({ id: entry.id, status })
      toast(message, { label: 'Undo', run: () => void setStatus.mutateAsync({ id: entry.id, status: entry.status }).catch(toastError) })
    } catch (error) {
      toastError(error)
    }
  }
  const passed = slotPassed(entry, now)
  return (
    <div className="mb-6 rounded-md bg-paper p-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Status {...entryMark(entry, now)} className="font-medium" />
        {entry.status === 'PLANNED' && !passed && (
          <Button size="sm" busy={setStatus.isPending} onClick={() => void change('READY', 'Marked as ready')}>
            Mark as ready
          </Button>
        )}
        {(entry.status === 'READY' || passed) && (
          <Button size="sm" variant="primary" busy={setStatus.isPending} onClick={() => void change('PUBLISHED', 'Marked as published')}>
            Mark as published
          </Button>
        )}
        {(entry.status === 'PUBLISHED' || entry.status === 'CANCELLED') && (
          <Button size="sm" busy={setStatus.isPending} onClick={() => void change('PLANNED', 'Back to planned')}>
            Back to planned
          </Button>
        )}
      </div>
      {passed && <p className="mt-2 text-ink-muted">Its time has passed. Did it go out, or does it need a new time below?</p>}
      {entry.status === 'READY' && !passed && <p className="mt-2 text-small text-ink-muted">You publish it yourself, then mark it here. CrewMate never posts for you.</p>}
    </div>
  )
}

export interface NewEntry {
  at: Date
  ideaId?: string
  libraryItemId?: string
}

function EntryForm({ entry, initial, onDone }: { entry?: Entry; initial?: EntryFormValue; onDone: () => void }) {
  const saved = useMemo(() => (entry ? toEntryForm(entry) : initial!), [entry, initial])
  const draft = useDraft(`entry.${entry?.id ?? 'new'}`, saved)
  const { value, update: set } = draft
  const { create, update, remove } = useEntryMutations()
  const [touched, setTouched] = useState(false)
  const errors = validateEntry(value)
  const mutation = entry ? update : create

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setTouched(true)
    if (Object.keys(errors).length) return
    const body = entryFormToRequest(value, entry)
    try {
      if (entry) await update.mutateAsync({ id: entry.id, body })
      else await create.mutateAsync(body)
      draft.reset()
      toast(entry ? 'Changes saved' : 'Added to your calendar')
      onDone()
    } catch {
      // Shown in the form.
    }
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      <DraftNotice show={draft.restored} onDiscard={() => draft.reset()} />
      <FormError error={mutation.error} />
      <TextField label="Title" required maxLength={ENTRY_LIMITS.title} limit={ENTRY_LIMITS.title} value={value.title} onValue={(title) => set({ title })} error={touched ? errors.title : null} autoFocus={!entry} />
      <TextField label="Date and time" required type="datetime-local" value={value.scheduledAt} onValue={(scheduledAt) => set({ scheduledAt })} error={touched ? errors.scheduledAt : null} />
      <div className="grid grid-cols-2 gap-4">
        <TextField label="Where" optional maxLength={ENTRY_LIMITS.platform} list="platforms" placeholder="e.g. YouTube" value={value.platform} onValue={(platform) => set({ platform })} />
        <Select label="Status" value={value.status} onValue={(status) => set({ status })} options={entryStatuses} />
      </div>
      <datalist id="platforms">
        {['YouTube', 'YouTube Shorts', 'Instagram', 'LinkedIn', 'TikTok', 'Newsletter', 'Podcast'].map((name) => (
          <option key={name} value={name} />
        ))}
      </datalist>
      <LinkedContent value={value} onChange={set} />
      <TextArea label="Notes" optional maxLength={ENTRY_LIMITS.notes} limit={ENTRY_LIMITS.notes} value={value.notes} onValue={(notes) => set({ notes })} />
      <div className="flex flex-wrap gap-2">
        <Button type="submit" variant="primary" busy={mutation.isPending} disabled={!!entry && !draft.dirty}>
          {entry ? 'Save changes' : 'Add to calendar'}
        </Button>
        {entry && (
          <ConfirmButton
            trigger={(open) => (
              <Button variant="quiet" className="text-danger" onClick={open}>
                <Trash2 /> Delete
              </Button>
            )}
            title="Delete this from your calendar?"
            description={`“${entry.title}” will be removed for good. Its idea and library item stay. To keep a record, set it to Cancelled instead.`}
            confirmLabel="Delete"
            onConfirm={async () => {
              try {
                await remove.mutateAsync(entry.id)
              } catch (error) {
                toastError(error)
                throw error
              }
              draft.reset()
              toast('Removed from your calendar')
              onDone()
            }}
          />
        )}
      </div>
    </form>
  )
}

/** Waits for the linked idea or item, whose title becomes the starting title. */
function NewEntryForm({ start, onDone }: { start: NewEntry; onDone: () => void }) {
  const idea = useIdea(start.ideaId)
  const item = useLibraryItem(start.libraryItemId)
  const at = start.at.getTime()
  const title = idea.data?.title ?? item.data?.title ?? ''
  const initial = useMemo<EntryFormValue>(
    () => ({
      title: title.slice(0, ENTRY_LIMITS.title),
      scheduledAt: toLocalInput(new Date(at).toISOString()),
      platform: '',
      status: 'PLANNED',
      ideaId: start.ideaId ?? '',
      libraryItemId: start.libraryItemId ?? '',
      notes: '',
    }),
    [title, at, start.ideaId, start.libraryItemId],
  )
  if (idea.isLoading || item.isLoading) return <Skeleton />
  return <EntryForm key={`${at}.${start.ideaId}.${start.libraryItemId}`} initial={initial} onDone={onDone} />
}

export function EntryPanel({ id, start, onClose }: { id?: string; start?: NewEntry; onClose: () => void }) {
  const { data, error, refetch } = useEntry(id)
  return (
    <SidePanel title={id ? 'Scheduled content' : 'Schedule content'} onClose={onClose}>
      {!id ? (
        start && <NewEntryForm start={start} onDone={onClose} />
      ) : data ? (
        <>
          <NextStep entry={data} />
          <EntryForm key={data.updatedAt} entry={data} onDone={onClose} />
          <EntryTasks entryId={data.id} />
        </>
      ) : error ? (
        <ErrorState error={error} what="this entry" onRetry={() => void refetch()} />
      ) : (
        <Skeleton />
      )}
    </SidePanel>
  )
}

