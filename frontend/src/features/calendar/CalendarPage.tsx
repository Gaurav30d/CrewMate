import { ChevronLeft, ChevronRight } from 'lucide-react'
import { motion } from 'motion/react'
import { useMemo, useState } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Page } from '../../components/layout/Page'
import { Button, IconButton } from '../../components/ui/Button'
import { FilterTabs } from '../../components/ui/FilterTabs'
import { Checkbox } from '../../components/ui/Field'
import { ErrorState, Skeleton } from '../../components/ui/states'
import { Status } from '../../components/ui/StatusMark'
import { toast, toastError } from '../../components/ui/toast'
import { addDays, endOfDay, formatDateTime, formatLongDate, fromDateParam, startOfDay, startOfWeek, toDateParam, weekLabel } from '../../lib/dates'
import { useMediaQuery } from '../../lib/useMediaQuery'
import { useNow } from '../../lib/useNow'
import { useOpenTasks } from '../tasks/api'
import { AgendaView } from './AgendaView'
import { toEntryRequest, useEntries, useEntryMutations, type Entry } from './api'
import { EntryPanel } from './EntryPanel'
import { TimeGrid } from './TimeGrid'

const nextHour = (now: Date) => new Date(now.getFullYear(), now.getMonth(), now.getDate(), now.getHours() + 1)

export default function CalendarPage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const now = useNow()
  const phone = useMediaQuery('(max-width: 639px)')
  const tablet = useMediaQuery('(max-width: 1023px)')
  const [direction, setDirection] = useState(0)

  const requested = params.get('view')
  const view = requested === 'day' || requested === 'week' ? requested : tablet && !phone ? 'day' : 'week'
  const dateParam = params.get('date')
  const today = toDateParam(now)
  const day = useMemo(() => fromDateParam(dateParam) ?? fromDateParam(today)!, [dateParam, today])
  const days = useMemo(() => (view === 'day' ? [day] : Array.from({ length: 7 }, (_, i) => addDays(startOfWeek(day), i))), [view, day])
  const showCancelled = params.has('cancelled')

  const entriesQuery = useEntries(startOfDay(days[0]), endOfDay(days[days.length - 1]))
  const entries = (entriesQuery.data ?? []).filter((entry) => showCancelled || entry.status !== 'CANCELLED')
  const tasks = useOpenTasks().data ?? []
  const { update } = useEntryMutations()

  const change = (patch: Record<string, string | null>) => {
    const next = new URLSearchParams(params)
    Object.entries(patch).forEach(([key, value]) => (value === null ? next.delete(key) : next.set(key, value)))
    return next
  }
  const go = (steps: number) => {
    setDirection(steps)
    setParams(change({ date: steps === 0 ? null : toDateParam(addDays(day, steps * (view === 'day' ? 1 : 7))) }))
  }
  const keep = change({ new: null, at: null, idea: null, item: null }).toString()
  const close = () => navigate({ pathname: '/app/calendar', search: keep })
  const create = (at: Date) => navigate({ pathname: '/app/calendar', search: change({ new: '1', at: at.toISOString() }).toString() })

  const move = async (entry: Entry, to: Date) => {
    if (to.toISOString() === entry.scheduledAt) return
    // PUT replaces the whole entry, so everything it holds goes back with the new time.
    const save = (scheduledAt: string) => update.mutateAsync({ id: entry.id, body: { ...toEntryRequest(entry), scheduledAt } })
    try {
      await save(to.toISOString())
      toast(`Moved to ${formatDateTime(to)}`, { label: 'Undo', run: () => void save(entry.scheduledAt).catch(toastError) })
    } catch (error) {
      toastError(error)
    }
  }

  const creating = params.has('new') && !id
  const at = params.get('at')
  const startAt = at && !Number.isNaN(Date.parse(at)) ? new Date(at) : nextHour(now)
  const search = keep ? `?${keep}` : ''
  const shared = { days, entries, tasks, now, search, onCreate: create }

  return (
    <Page
      title="Calendar"
      heading={view === 'day' ? formatLongDate(day) : weekLabel(days[0])}
      width="wide"
      actions={
        <Button variant="primary" onClick={() => navigate({ pathname: '/app/calendar', search: change({ new: '1', at: null }).toString() })}>
          Schedule content
        </Button>
      }
      panel={
        (id || creating) && (
          <EntryPanel key={id ?? `new.${at}`} id={id} start={{ at: startAt, ideaId: params.get('idea') ?? undefined, libraryItemId: params.get('item') ?? undefined }} onClose={close} />
        )
      }
    >
      <div className="mb-4 flex flex-wrap items-center gap-x-4 gap-y-2">
        <div className="flex items-center gap-1">
          <IconButton label={view === 'day' ? 'Previous day' : 'Previous week'} onClick={() => go(-1)}>
            <ChevronLeft />
          </IconButton>
          <Button size="sm" onClick={() => go(0)}>
            Today
          </Button>
          <IconButton label={view === 'day' ? 'Next day' : 'Next week'} onClick={() => go(1)}>
            <ChevronRight />
          </IconButton>
        </div>
        <FilterTabs label="Calendar view" value={view} onValue={(value) => setParams(change({ view: value }))} options={[{ value: 'day', label: 'Day' }, { value: 'week', label: 'Week' }]} />
        <Checkbox label="Show cancelled" checked={showCancelled} onChange={(e) => setParams(change({ cancelled: e.target.checked ? '1' : null }))} className="items-center! [&>input]:mt-0" />
        {entriesQuery.isFetching && !entriesQuery.isPending && <span className="text-small text-ink-muted">Updating…</span>}
      </div>
      {entriesQuery.isError && <ErrorState error={entriesQuery.error} what="your calendar" onRetry={() => void entriesQuery.refetch()} />}
      {entriesQuery.isPending ? (
        <Skeleton rows={7} />
      ) : (
        <motion.div key={days[0].getTime() + view} initial={{ opacity: 0, x: 24 * Math.sign(direction) }} animate={{ opacity: 1, x: 0 }} transition={{ duration: 0.2 }}>
          {phone ? <AgendaView {...shared} /> : <TimeGrid {...shared} selectedId={id} onMove={(entry, to) => void move(entry, to)} />}
        </motion.div>
      )}
      <div className="mt-4 flex flex-wrap gap-x-5 gap-y-1.5 text-small text-ink-muted">
        <Status mark="loose" label="Planned" />
        <Status mark="ready" label="Ready to publish" />
        <Status mark="done" label="Published" />
        <span className="inline-flex items-center gap-1.5">
          <span className="size-3.5 rounded-sm border border-mustard-ink bg-mustard-soft" /> Slot passed
        </span>
        {!phone && <span>Drag to move, or open an entry to change its time.</span>}
      </div>
    </Page>
  )
}
