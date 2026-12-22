import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Mark } from '../../components/ui/StatusMark'
import { fetchAll, http } from '../../lib/http'
import type { Instant, PagedResponse, Uuid } from '../../types/api'

export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'COMPLETED'
export type TaskType = 'RECORD' | 'EDIT' | 'SCRIPT' | 'THUMBNAIL' | 'CAPTION' | 'PUBLISH' | 'OTHER'
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH'

export interface TaskRequest {
  title: string
  description: string | null
  taskType: TaskType
  priority: TaskPriority
  status?: TaskStatus
  calendarEntryId: Uuid | null
  dueAt: Instant | null
  reminderAt: Instant | null
}

export interface Task extends Required<TaskRequest> {
  id: Uuid
  createdAt: Instant
  updatedAt: Instant
}

export const TASK_LIMITS = { title: 200, description: 2000 }

export const taskTypes: { value: TaskType; label: string }[] = [
  { value: 'SCRIPT', label: 'Script' },
  { value: 'RECORD', label: 'Record' },
  { value: 'EDIT', label: 'Edit' },
  { value: 'THUMBNAIL', label: 'Thumbnail' },
  { value: 'CAPTION', label: 'Caption' },
  { value: 'PUBLISH', label: 'Publish' },
  { value: 'OTHER', label: 'Other' },
]
export const taskTypeLabel = (type: TaskType) => taskTypes.find((t) => t.value === type)?.label ?? type

export const taskPriorities: { value: TaskPriority; label: string }[] = [
  { value: 'HIGH', label: 'High' },
  { value: 'MEDIUM', label: 'Medium' },
  { value: 'LOW', label: 'Low' },
]

export const taskStatuses: { value: TaskStatus; label: string }[] = [
  { value: 'TODO', label: 'To do' },
  { value: 'IN_PROGRESS', label: 'In progress' },
  { value: 'COMPLETED', label: 'Completed' },
]

export const isOverdue = (task: Pick<Task, 'dueAt' | 'status'>, now: Date) =>
  task.status !== 'COMPLETED' && task.dueAt !== null && new Date(task.dueAt) < now

export function taskMark(task: Pick<Task, 'dueAt' | 'status'>, now: Date): { mark: Mark; label: string } {
  if (task.status === 'COMPLETED') return { mark: 'done', label: 'Completed' }
  if (isOverdue(task, now)) return { mark: 'overdue', label: 'Overdue' }
  if (task.status === 'IN_PROGRESS') return { mark: 'progress', label: 'In progress' }
  return { mark: 'loose', label: 'To do' }
}

const listTasks = async (params: { status: TaskStatus; page?: number; size?: number }) =>
  (await http.get<PagedResponse<Task>>('/api/tasks', { params })).data

const byDue = (a: Task, b: Task) =>
  (a.dueAt ? Date.parse(a.dueAt) : Infinity) - (b.dueAt ? Date.parse(b.dueAt) : Infinity) || Date.parse(a.createdAt) - Date.parse(b.createdAt)

/** Asked for by status: the unfiltered list starts with the oldest finished work. */
export const useOpenTasks = () =>
  useQuery({
    queryKey: ['tasks', 'open'],
    queryFn: async () => {
      const [todo, doing] = await Promise.all(
        (['TODO', 'IN_PROGRESS'] as const).map((status) => fetchAll((page, size) => listTasks({ status, page, size }))),
      )
      return [...todo, ...doing].sort(byDue)
    },
  })

export const useCompletedTasks = (enabled: boolean) =>
  useInfiniteQuery({
    queryKey: ['tasks', 'completed'],
    queryFn: ({ pageParam }) => listTasks({ status: 'COMPLETED', page: pageParam, size: 30 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.last ? undefined : last.page + 1),
    enabled,
  })

export const useTask = (id: Uuid | undefined) =>
  useQuery({
    queryKey: ['tasks', 'one', id],
    queryFn: async () => (await http.get<Task>(`/api/tasks/${id}`)).data,
    enabled: !!id,
  })

export function useTaskMutations() {
  const client = useQueryClient()
  const onSuccess = () => client.invalidateQueries({ queryKey: ['tasks'] })
  return {
    create: useMutation({ mutationFn: async (body: TaskRequest) => (await http.post<Task>('/api/tasks', body)).data, onSuccess }),
    update: useMutation({
      mutationFn: async ({ id, body }: { id: Uuid; body: TaskRequest }) => (await http.put<Task>(`/api/tasks/${id}`, body)).data,
      onSuccess,
    }),
    setStatus: useMutation({
      mutationFn: async ({ id, status }: { id: Uuid; status: TaskStatus }) => (await http.patch<Task>(`/api/tasks/${id}/status`, { status })).data,
      onSuccess,
    }),
    remove: useMutation({
      mutationFn: (id: Uuid) => http.delete(`/api/tasks/${id}`),
      onSuccess: (_, id) => {
        client.removeQueries({ queryKey: ['tasks', 'one', id] })
        return onSuccess()
      },
    }),
  }
}
