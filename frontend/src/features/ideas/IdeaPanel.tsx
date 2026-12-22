import { CalendarPlus, PencilLine, Trash2 } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { ConfirmButton } from '../../components/ui/Dialog'
import { DraftNotice } from '../../components/ui/DraftNotice'
import { Select, TextArea, TextField } from '../../components/ui/Field'
import { ErrorState, FormError, Skeleton } from '../../components/ui/states'
import { SidePanel } from '../../components/ui/SidePanel'
import { toast, toastError } from '../../components/ui/toast'
import { formatDate } from '../../lib/dates'
import { useDraft } from '../../lib/drafts'
import { IDEA_LIMITS, ideaStatus, useIdea, useIdeaMutations, type Idea, type IdeaStatus } from './api'

const statusOptions = (Object.keys(ideaStatus) as IdeaStatus[]).map((value) => ({ value, label: ideaStatus[value].label }))
const EMPTY = { title: '', description: '', category: '', status: 'IDEA' as IdeaStatus }

function IdeaForm({ idea, onDone }: { idea?: Idea; onDone: (saved?: Idea) => void }) {
  const [saved, setSaved] = useState(() =>
    idea ? { title: idea.title, description: idea.description ?? '', category: idea.category ?? '', status: idea.status } : EMPTY,
  )
  const draft = useDraft(`idea.${idea?.id ?? 'new'}`, saved)
  const { create, update, remove } = useIdeaMutations()
  const [touched, setTouched] = useState(false)
  const { title, description, category, status } = draft.value
  const mutation = idea ? update : create

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setTouched(true)
    if (!title.trim()) return
    const body = { title: title.trim(), description: description.trim() || null, category: category.trim() || null, status }
    try {
      const result = idea ? await update.mutateAsync({ id: idea.id, body }) : await create.mutateAsync(body)
      const next = { title: result.title, description: result.description ?? '', category: result.category ?? '', status: result.status }
      setSaved(next)
      draft.reset(next)
      toast(idea ? 'Idea saved' : 'Idea added to your vault')
      onDone(result)
    } catch {
      // Shown in the form.
    }
  }

  return (
    <form onSubmit={submit} className="grid gap-4">
      <DraftNotice show={draft.restored} onDiscard={() => draft.reset()} />
      <FormError error={mutation.error} />
      <TextField label="Title" required maxLength={IDEA_LIMITS.title} limit={IDEA_LIMITS.title} value={title} onValue={(v) => draft.update({ title: v })} error={touched && !title.trim() ? 'Give the idea a title.' : null} autoFocus={!idea} />
      <TextArea label="Notes" optional rows={6} maxLength={IDEA_LIMITS.description} limit={IDEA_LIMITS.description} value={description} onValue={(v) => draft.update({ description: v })} />
      <div className="grid gap-4 sm:grid-cols-2">
        <TextField label="Category" optional maxLength={IDEA_LIMITS.category} value={category} onValue={(v) => draft.update({ category: v })} />
        <Select label="Status" value={status} onValue={(v) => draft.update({ status: v })} options={statusOptions} />
      </div>
      <div className="flex gap-2">
        <Button type="submit" variant="primary" busy={mutation.isPending} disabled={!!idea && !draft.dirty}>
          {idea ? 'Save changes' : 'Add idea'}
        </Button>
        {idea && draft.dirty && (
          <Button variant="quiet" onClick={() => draft.reset()}>
            Undo changes
          </Button>
        )}
      </div>
      {idea && (
        <div className="mt-3 border-t border-line pt-5">
          <h3 className="mb-3 text-section">Take it further</h3>
          <div className="flex flex-wrap gap-2">
            <Button asChild>
              <Link to={`/app/studio/hooks?idea=${idea.id}`}>
                <PencilLine /> Find a hook
              </Link>
            </Button>
            <Button asChild>
              <Link to={`/app/calendar?new=1&idea=${idea.id}`}>
                <CalendarPlus /> Schedule
              </Link>
            </Button>
            <ConfirmButton
              trigger={(open) => (
                <Button variant="quiet" className="text-danger" onClick={open}>
                  <Trash2 /> Delete
                </Button>
              )}
              title="Delete this idea?"
              description={`“${idea.title}” will be gone for good.`}
              confirmLabel="Delete idea"
              onConfirm={async () => {
                try {
                  await remove.mutateAsync(idea.id)
                } catch (error) {
                  toastError(error)
                  throw error
                }
                draft.reset()
                toast('Idea deleted')
                onDone()
              }}
            />
          </div>
          <p className="mt-5 text-small text-ink-muted">Added {formatDate(idea.createdAt)}</p>
        </div>
      )}
    </form>
  )
}

export function IdeaPanel({ id, onClose, onCreated }: { id?: string; onClose: () => void; onCreated: (idea: Idea) => void }) {
  const { data, error, refetch } = useIdea(id)
  return (
    <SidePanel title={id ? 'Idea' : 'New idea'} onClose={onClose}>
      {!id ? (
        <IdeaForm onDone={(idea) => idea && onCreated(idea)} />
      ) : data ? (
        <IdeaForm key={data.id} idea={data} onDone={(saved) => !saved && onClose()} />
      ) : error ? (
        <ErrorState error={error} what="this idea" onRetry={() => void refetch()} />
      ) : (
        <Skeleton />
      )}
    </SidePanel>
  )
}
