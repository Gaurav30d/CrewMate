import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Mark } from '../../components/ui/StatusMark'
import { http } from '../../lib/http'
import type { Instant, PagedResponse, Uuid } from '../../types/api'

export type IdeaStatus = 'IDEA' | 'PLANNED' | 'IN_PROGRESS' | 'COMPLETED'

export interface Idea {
  id: Uuid
  title: string
  description: string | null
  category: string | null
  status: IdeaStatus
  createdAt: Instant
  updatedAt: Instant
}

export interface IdeaRequest {
  title: string
  description: string | null
  category: string | null
  status?: IdeaStatus
}

export const IDEA_LIMITS = { title: 200, description: 2000, category: 100 }

export const ideaStatus: Record<IdeaStatus, { label: string; mark: Mark }> = {
  IDEA: { label: 'Idea', mark: 'loose' },
  PLANNED: { label: 'Planned', mark: 'loose' },
  IN_PROGRESS: { label: 'In progress', mark: 'progress' },
  COMPLETED: { label: 'Completed', mark: 'done' },
}

export const listIdeas = async (params: { status?: IdeaStatus; page?: number; size?: number }) =>
  (await http.get<PagedResponse<Idea>>('/api/ideas', { params })).data

export const createIdea = async (body: IdeaRequest) => (await http.post<Idea>('/api/ideas', body)).data

export const useIdeas = (status?: IdeaStatus) =>
  useInfiniteQuery({
    queryKey: ['ideas', 'list', status ?? 'ALL'],
    queryFn: ({ pageParam }) => listIdeas({ status, page: pageParam, size: 30 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.last ? undefined : last.page + 1),
  })

export const useRecentIdeas = (size: number) =>
  useQuery({ queryKey: ['ideas', 'recent', size], queryFn: () => listIdeas({ size }) })

export const useIdea = (id: Uuid | null | undefined) =>
  useQuery({
    queryKey: ['ideas', 'one', id],
    queryFn: async () => (await http.get<Idea>(`/api/ideas/${id}`)).data,
    enabled: !!id,
  })

export function useIdeaMutations() {
  const client = useQueryClient()
  const onSuccess = () => client.invalidateQueries({ queryKey: ['ideas'] })
  return {
    create: useMutation({ mutationFn: createIdea, onSuccess }),
    update: useMutation({
      mutationFn: async ({ id, body }: { id: Uuid; body: IdeaRequest }) => (await http.put<Idea>(`/api/ideas/${id}`, body)).data,
      onSuccess: (idea) => {
        client.setQueryData(['ideas', 'one', idea.id], idea)
        return onSuccess()
      },
    }),
    remove: useMutation({
      mutationFn: (id: Uuid) => http.delete(`/api/ideas/${id}`),
      onSuccess: (_, id) => {
        client.removeQueries({ queryKey: ['ideas', 'one', id] })
        return onSuccess()
      },
    }),
  }
}
