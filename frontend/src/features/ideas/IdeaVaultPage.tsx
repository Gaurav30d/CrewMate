import { Sparkles } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Page } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { FilterTabs } from '../../components/ui/FilterTabs'
import { LoadMore } from '../../components/ui/LoadMore'
import { EmptyState, ErrorState, Skeleton } from '../../components/ui/states'
import { Status } from '../../components/ui/StatusMark'
import { toastError } from '../../components/ui/toast'
import { cx } from '../../lib/cx'
import { relativeDay } from '../../lib/dates'
import { readDraft, removeDraft, writeDraft } from '../../lib/drafts'
import { IDEA_LIMITS, ideaStatus, useIdeaMutations, useIdeas, type IdeaStatus } from './api'
import { IdeaPanel } from './IdeaPanel'

const filters: { value: IdeaStatus | 'ALL'; label: string }[] = [
  { value: 'ALL', label: 'All' },
  { value: 'IDEA', label: 'Ideas' },
  { value: 'PLANNED', label: 'Planned' },
  { value: 'IN_PROGRESS', label: 'In progress' },
  { value: 'COMPLETED', label: 'Completed' },
]

/** One line, one Enter: the fastest way to get a thought out of your head. */
export function QuickCapture({ label = 'Write down an idea' }: { label?: string }) {
  const { create } = useIdeaMutations()
  const [title, setTitle] = useState(() => readDraft<string>('quick-idea') ?? '')
  const change = (value: string) => {
    setTitle(value)
    if (value) writeDraft('quick-idea', value)
    else removeDraft('quick-idea')
  }
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (!title.trim() || create.isPending) return
    try {
      await create.mutateAsync({ title: title.trim(), description: null, category: null })
      change('')
    } catch (error) {
      toastError(error)
    }
  }
  return (
    <form onSubmit={submit} className="flex gap-2">
      <input className="field" aria-label={label} placeholder={`${label}…`} maxLength={IDEA_LIMITS.title} value={title} onChange={(e) => change(e.target.value)} />
      <Button type="submit" className="h-11" busy={create.isPending} disabled={!title.trim()}>
        Add
      </Button>
    </form>
  )
}

export default function IdeaVaultPage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const status = filters.find((f) => f.value === params.get('status'))?.value ?? 'ALL'
  const creating = params.has('new') && !id
  const ideas = useIdeas(status === 'ALL' ? undefined : status)
  const items = ideas.data?.pages.flatMap((page) => page.content) ?? []
  const search = status === 'ALL' ? '' : `?status=${status}`
  const close = () => navigate(`/app/ideas${search}`)

  return (
    <Page
      title="Idea Vault"
      intro="Loose thoughts live here until you’re ready for them."
      actions={
        <Button asChild>
          <Link to="/app/studio/ideas">
            <Sparkles /> Suggest ideas
          </Link>
        </Button>
      }
      panel={(id || creating) && <IdeaPanel key={id ?? 'new'} id={id} onClose={close} onCreated={(idea) => navigate(`/app/ideas/${idea.id}`, { replace: true })} />}
    >
      <QuickCapture />
      <div className="mt-6 border-b border-line pb-3">
        <FilterTabs label="Filter by status" value={status} onValue={(value) => setParams(value === 'ALL' ? {} : { status: value })} options={filters} />
      </div>
      {ideas.isPending ? (
        <Skeleton rows={6} />
      ) : ideas.isError && !items.length ? (
        <ErrorState error={ideas.error} what="your ideas" onRetry={() => void ideas.refetch()} />
      ) : !items.length ? (
        status === 'ALL' ? (
          <EmptyState title="Nothing in the vault yet" note="messy is fine">
            Write the first thing that comes to mind in the box above. It doesn’t need to be good, only written down.
          </EmptyState>
        ) : (
          <EmptyState title="No ideas with this status" action={<Button onClick={() => setParams({})}>Show all ideas</Button>} />
        )
      ) : (
        <ul>
          {items.map((idea) => (
            <li key={idea.id} className="border-b border-line">
              <Link to={`/app/ideas/${idea.id}${search}`} className={cx('-mx-2 flex items-start gap-4 rounded-md px-2 py-3 hover:bg-sunk/60', idea.id === id && 'bg-sunk')}>
                <span className="min-w-0 flex-1">
                  <span className="block font-medium break-words">{idea.title}</span>
                  {idea.description && <span className="line-clamp-1 text-ink-muted">{idea.description}</span>}
                  <span className="mt-0.5 block text-small text-ink-muted">
                    {[idea.category, relativeDay(idea.createdAt)].filter(Boolean).join(' · ')}
                  </span>
                </span>
                <Status {...ideaStatus[idea.status]} className="text-small text-ink-muted" />
              </Link>
            </li>
          ))}
        </ul>
      )}
      <LoadMore query={ideas} />
    </Page>
  )
}
