import { Link, useSearchParams } from 'react-router-dom'
import { Page } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { FilterTabs } from '../../components/ui/FilterTabs'
import { LoadMore } from '../../components/ui/LoadMore'
import { EmptyState, ErrorState, Skeleton } from '../../components/ui/states'
import { relativeDay } from '../../lib/dates'
import { contentTypeLabel, itemPath, platformLabel, platforms, useLibrary, useRepurposedList, type ContentType } from './api'

const filters: { value: ContentType | 'ALL'; label: string }[] = [
  { value: 'ALL', label: 'Hooks and scripts' },
  { value: 'SCRIPT', label: 'Scripts' },
  { value: 'HOOK', label: 'Hooks' },
  { value: 'REPURPOSED', label: 'Repurposed' },
]

export default function LibraryPage() {
  const [params, setParams] = useSearchParams()
  const type = filters.find((f) => f.value === params.get('type'))?.value ?? 'ALL'
  const platform = platforms.find((p) => p.value === params.get('platform'))?.value
  const repurposedView = type === 'REPURPOSED'
  const library = useLibrary(type === 'ALL' ? undefined : type, !repurposedView)
  const repurposed = useRepurposedList(platform, repurposedView)
  const query = repurposedView ? repurposed : library
  const rows = repurposedView
    ? (repurposed.data?.pages.flatMap((p) => p.content) ?? []).map((i) => ({ id: i.id, title: i.title, preview: i.hook, to: `/app/library/repurposed/${i.id}`, kind: platformLabel(i.platform), at: i.updatedAt }))
    : (library.data?.pages.flatMap((p) => p.content) ?? []).map((i) => ({ id: i.id, title: i.title, preview: i.content, to: itemPath(i), kind: contentTypeLabel[i.contentType], at: i.updatedAt }))

  return (
    <Page
      title="Content Library"
      intro="Hooks, scripts and drafts you decided to keep."
      actions={
        <Button asChild variant="primary">
          <Link to="/app/library/new">Write something</Link>
        </Button>
      }
    >
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-line pb-3">
        <FilterTabs label="Filter by type" value={type} onValue={(value) => setParams(value === 'ALL' ? {} : { type: value })} options={filters} />
        {repurposedView && (
          <select className="field w-auto" aria-label="Filter by platform" value={platform ?? ''} onChange={(e) => setParams(e.target.value ? { type, platform: e.target.value } : { type })}>
            <option value="">All platforms</option>
            {platforms.map((p) => (
              <option key={p.value} value={p.value}>
                {p.label}
              </option>
            ))}
          </select>
        )}
      </div>
      {query.isPending ? (
        <Skeleton rows={6} />
      ) : query.isError && !rows.length ? (
        <ErrorState error={query.error} what="your library" onRetry={() => void query.refetch()} />
      ) : !rows.length ? (
        type === 'ALL' ? (
          <EmptyState title="Your shelf is empty" note="for now" action={<Button asChild><Link to="/app/studio/hooks">Open AI Studio</Link></Button>}>
            Save a hook or script from AI Studio, or write one yourself.
          </EmptyState>
        ) : (
          <EmptyState title="Nothing here yet" action={<Button onClick={() => setParams({})}>Show hooks and scripts</Button>} />
        )
      ) : (
        <ul>
          {rows.map((row) => (
            <li key={row.id} className="border-b border-line">
              <Link to={row.to} className="-mx-2 flex items-start gap-5 rounded-md px-2 py-3 hover:bg-sunk/60">
                <span className="min-w-0 flex-1">
                  <span className="block font-medium break-words">{row.title}</span>
                  <span className="line-clamp-1 text-ink-muted">{row.preview}</span>
                </span>
                <span className="shrink-0 text-right text-small text-ink-muted">
                  <span className="block">{row.kind}</span>
                  {relativeDay(row.at)}
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
      <LoadMore query={query} />
    </Page>
  )
}
