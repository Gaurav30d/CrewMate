import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { http } from '../../lib/http'
import type { Instant, PagedResponse, Uuid } from '../../types/api'

export interface Notification {
  id: Uuid
  title: string
  message: string
  type: 'TASK_REMINDER' | 'CONTENT_UPDATE' | 'SYSTEM'
  referenceId: Uuid | null
  read: boolean
  createdAt: Instant
}

/** There is no live push, so unread items are checked every minute while the tab is visible. */
const POLL = { refetchInterval: 60_000, refetchIntervalInBackground: false }

export const useUnreadCount = () =>
  useQuery({
    queryKey: ['notifications', 'count'],
    queryFn: async () => (await http.get<{ unreadCount: number }>('/api/notifications/unread/count')).data.unreadCount,
    ...POLL,
  })

export const useUnread = (size: number) =>
  useQuery({
    queryKey: ['notifications', 'unread', size],
    queryFn: async () => (await http.get<PagedResponse<Notification>>('/api/notifications/unread', { params: { size } })).data.content,
    ...POLL,
  })

export const useNotifications = () =>
  useInfiniteQuery({
    queryKey: ['notifications', 'list'],
    queryFn: async ({ pageParam }) => (await http.get<PagedResponse<Notification>>('/api/notifications', { params: { page: pageParam, size: 30 } })).data,
    initialPageParam: 0,
    getNextPageParam: (last) => (last.last ? undefined : last.page + 1),
  })

export function useNotificationMutations() {
  const client = useQueryClient()
  const onSuccess = () => client.invalidateQueries({ queryKey: ['notifications'] })
  return {
    markRead: useMutation({ mutationFn: (id: Uuid) => http.patch(`/api/notifications/${id}/read`), onSuccess }),
    markAllRead: useMutation({ mutationFn: () => http.patch('/api/notifications/read-all'), onSuccess }),
    remove: useMutation({ mutationFn: (id: Uuid) => http.delete(`/api/notifications/${id}`), onSuccess }),
  }
}
