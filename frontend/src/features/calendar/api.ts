import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Mark } from '../../components/ui/StatusMark'
import { endOfDay } from '../../lib/dates'
import { fetchAll, http } from '../../lib/http'
import type { Instant, PagedResponse, Uuid } from '../../types/api'

export type CalendarStatus = 'PLANNED' | 'READY' | 'PUBLISHED' | 'CANCELLED'

export interface EntryRequest {
  title: string
  scheduledAt: Instant
  platform: string | null
  status?: CalendarStatus
  ideaId: Uuid | null
  libraryItemId: Uuid | null
  notes: string | null
}

export interface Entry extends Required<EntryRequest> {
  id: Uuid
  createdAt: Instant
  updatedAt: Instant
}

export const ENTRY_LIMITS = { title: 200, platform: 100, notes: 2000 }

export const entryStatuses: { value: CalendarStatus; label: string }[] = [
  { value: 'PLANNED', label: 'Planned' },
  { value: 'READY', label: 'Ready' },
  { value: 'PUBLISHED', label: 'Published' },
  { value: 'CANCELLED', label: 'Cancelled' },
]

/** Worked out here, not by the backend: the time has gone but nobody said it was published. */
export const slotPassed = (entry: Pick<Entry, 'status' | 'scheduledAt'>, now: Date) =>
  (entry.status === 'PLANNED' || entry.status === 'READY') && new Date(entry.scheduledAt) < now

export function entryMark(entry: Pick<Entry, 'status' | 'scheduledAt'>, now: Date): { mark: Mark; label: string } {
  if (slotPassed(entry, now)) return { mark: entry.status === 'READY' ? 'ready' : 'loose', label: 'Slot passed' }
  if (entry.status === 'READY') return { mark: 'ready', label: 'Ready' }
  if (entry.status === 'PUBLISHED') return { mark: 'done', label: 'Published' }
  if (entry.status === 'CANCELLED') return { mark: 'cancelled', label: 'Cancelled' }
  return { mark: 'loose', label: 'Planned' }
}

export const toEntryRequest = (entry: Entry): EntryRequest => ({
  title: entry.title,
  scheduledAt: entry.scheduledAt,
  platform: entry.platform,
  status: entry.status,
  ideaId: entry.ideaId,
  libraryItemId: entry.libraryItemId,
  notes: entry.notes,
})

const listEntries = async (params: { status?: CalendarStatus; from?: Instant; to?: Instant; page?: number; size?: number }) =>
  (await http.get<PagedResponse<Entry>>('/api/calendar', { params })).data

export const useEntries = (from: Date, to: Date) =>
  useQuery({
    queryKey: ['calendar', 'range', from.toISOString(), to.toISOString()],
    queryFn: () => fetchAll((page, size) => listEntries({ from: from.toISOString(), to: to.toISOString(), page, size })),
    placeholderData: (previous) => previous,
  })

/** Planned or ready entries whose time has gone. Loads through the end of today, then filters by the clock. */
export const usePassedEntries = (now: Date) =>
  useQuery({
    queryKey: ['calendar', 'passed', endOfDay(now).toISOString()],
    queryFn: async () => {
      const to = endOfDay(now).toISOString()
      const lists = await Promise.all(
        (['PLANNED', 'READY'] as const).map((status) => fetchAll((page, size) => listEntries({ status, to, page, size }))),
      )
      return lists.flat().sort((a, b) => Date.parse(b.scheduledAt) - Date.parse(a.scheduledAt))
    },
    select: (entries) => entries.filter((entry) => slotPassed(entry, now)),
  })

const entryQuery = (id: Uuid | null | undefined) => ({
  queryKey: ['calendar', 'one', id],
  queryFn: async () => (await http.get<Entry>(`/api/calendar/${id}`)).data,
  enabled: !!id,
})

export const useEntry = (id: Uuid | null | undefined) => useQuery(entryQuery(id))

/** Titles of the entries that tasks belong to. */
export function useEntryTitles(ids: (Uuid | null)[]) {
  const unique = [...new Set(ids.filter((id): id is Uuid => !!id))]
  return useQueries({
    queries: unique.map(entryQuery),
    combine: (results) => new Map(results.flatMap((result) => (result.data ? [[result.data.id, result.data.title] as const] : []))),
  })
}

export function useEntryMutations() {
  const client = useQueryClient()
  const onSuccess = () => client.invalidateQueries({ queryKey: ['calendar'] })
  return {
    create: useMutation({ mutationFn: async (body: EntryRequest) => (await http.post<Entry>('/api/calendar', body)).data, onSuccess }),
    update: useMutation({
      mutationFn: async ({ id, body }: { id: Uuid; body: EntryRequest }) => (await http.put<Entry>(`/api/calendar/${id}`, body)).data,
      onSuccess,
    }),
    setStatus: useMutation({
      mutationFn: async ({ id, status }: { id: Uuid; status: CalendarStatus }) =>
        (await http.patch<Entry>(`/api/calendar/${id}/status`, { status })).data,
      onSuccess,
    }),
    remove: useMutation({
      mutationFn: (id: Uuid) => http.delete(`/api/calendar/${id}`),
      onSuccess: (_, id) => {
        client.removeQueries({ queryKey: ['calendar', 'one', id] })
        return onSuccess()
      },
    }),
  }
}
