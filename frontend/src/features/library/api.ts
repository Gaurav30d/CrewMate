import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { http } from '../../lib/http'
import type { Instant, PagedResponse, Uuid } from '../../types/api'

export type ContentType = 'HOOK' | 'SCRIPT' | 'REPURPOSED'
export type Platform = 'INSTAGRAM_REEL' | 'YOUTUBE_SHORT' | 'LINKEDIN_POST' | 'INSTAGRAM_CAPTION'
export type SourceType = 'HOOK' | 'SCRIPT' | 'IDEA' | 'OTHER'

export interface LibraryItem {
  id: Uuid
  title: string
  contentType: ContentType
  content: string
  createdAt: Instant
  updatedAt: Instant
}

export interface ScriptSection {
  label: string
  spokenText: string
  visualSuggestion: string | null
}

export interface RepurposedFields {
  title: string
  hook: string
  sections: ScriptSection[]
  body: string | null
  caption: string | null
  callToAction: string
  hashtags: string[]
  estimatedDurationSeconds: number | null
}

export interface RepurposedItem extends RepurposedFields {
  id: Uuid
  platform: Platform
  sourceLibraryItemId: Uuid | null
  sourceType: SourceType | null
  createdAt: Instant
  updatedAt: Instant
}

export interface RepurposedDraft extends RepurposedFields {
  platform: Platform
  sourceLibraryItemId: Uuid | null
  sourceType: SourceType | null
}

export const LIBRARY_LIMITS = { title: 200, content: 10_000 }

export const contentTypeLabel: Record<ContentType, string> = { HOOK: 'Hook', SCRIPT: 'Script', REPURPOSED: 'Repurposed' }

export const platforms: { value: Platform; label: string }[] = [
  { value: 'YOUTUBE_SHORT', label: 'YouTube Short' },
  { value: 'INSTAGRAM_REEL', label: 'Instagram Reel' },
  { value: 'INSTAGRAM_CAPTION', label: 'Instagram caption' },
  { value: 'LINKEDIN_POST', label: 'LinkedIn post' },
]
export const platformLabel = (platform: Platform) => platforms.find((p) => p.value === platform)?.label ?? platform
export const isVideoPlatform = (platform: Platform) => platform === 'YOUTUBE_SHORT' || platform === 'INSTAGRAM_REEL'

export const itemPath = (item: { id: Uuid; contentType: ContentType }) =>
  item.contentType === 'REPURPOSED' ? `/app/library/repurposed/${item.id}` : `/app/library/${item.id}`

const listItems = async (params: { contentType?: ContentType; page?: number; size?: number }) =>
  (await http.get<PagedResponse<LibraryItem>>('/api/library', { params })).data

const nextPage = { initialPageParam: 0, getNextPageParam: (last: PagedResponse<unknown>) => (last.last ? undefined : last.page + 1) }

export const useLibrary = (contentType?: ContentType, enabled = true) =>
  useInfiniteQuery({
    queryKey: ['library', 'list', contentType ?? 'ALL'],
    queryFn: ({ pageParam }) => listItems({ contentType, page: pageParam, size: 30 }),
    enabled,
    ...nextPage,
  })

export const useRepurposedList = (platform: Platform | undefined, enabled: boolean) =>
  useInfiniteQuery({
    queryKey: ['library', 'repurposed', platform ?? 'ALL'],
    queryFn: async ({ pageParam }) =>
      (await http.get<PagedResponse<RepurposedItem>>('/api/library/repurposed', { params: { platform, page: pageParam, size: 30 } })).data,
    enabled,
    ...nextPage,
  })

export type LibraryOption = Pick<LibraryItem, 'id' | 'title' | 'contentType'>

/** The most recent items, for pickers. The backend lists repurposed drafts separately from hooks and scripts. */
export const useLibraryOptions = () =>
  useQuery({
    queryKey: ['library', 'options'],
    queryFn: async (): Promise<LibraryOption[]> => {
      const [items, repurposed] = await Promise.all([
        listItems({ size: 100 }),
        http.get<PagedResponse<RepurposedItem>>('/api/library/repurposed', { params: { size: 100 } }),
      ])
      return [...items.content, ...repurposed.data.content.map(({ id, title }) => ({ id, title, contentType: 'REPURPOSED' as const }))]
    },
  })

export const useLibraryItem = (id: Uuid | null | undefined) =>
  useQuery({
    queryKey: ['library', 'one', id],
    queryFn: async () => (await http.get<LibraryItem>(`/api/library/${id}`)).data,
    enabled: !!id,
  })

export const useRepurposedItem = (id: Uuid) =>
  useQuery({
    queryKey: ['library', 'repurposed-one', id],
    queryFn: async () => (await http.get<RepurposedItem>(`/api/library/repurposed/${id}`)).data,
  })

export function useLibraryMutations() {
  const client = useQueryClient()
  const onSuccess = () => client.invalidateQueries({ queryKey: ['library'] })
  return {
    create: useMutation({
      mutationFn: async (body: { title: string; contentType: 'HOOK' | 'SCRIPT'; content: string }) => (await http.post<LibraryItem>('/api/library', body)).data,
      onSuccess,
    }),
    update: useMutation({
      mutationFn: async ({ id, body }: { id: Uuid; body: { title: string; content: string } }) => (await http.put<LibraryItem>(`/api/library/${id}`, body)).data,
      onSuccess,
    }),
    remove: useMutation({
      mutationFn: (id: Uuid) => http.delete(`/api/library/${id}`),
      onSuccess: (_, id) => {
        client.removeQueries({ queryKey: ['library', 'one', id] })
        client.removeQueries({ queryKey: ['library', 'repurposed-one', id] })
        return onSuccess()
      },
    }),
    saveDrafts: useMutation({
      mutationFn: async (drafts: RepurposedDraft[]) => (await http.post<{ items: RepurposedItem[] }>('/api/library/repurposed/batch', { drafts })).data.items,
      onSuccess,
    }),
    updateRepurposed: useMutation({
      mutationFn: async ({ id, body }: { id: Uuid; body: RepurposedFields }) => (await http.put<RepurposedItem>(`/api/library/repurposed/${id}`, body)).data,
      onSuccess,
    }),
  }
}
