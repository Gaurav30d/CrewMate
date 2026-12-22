import { addDays, endOfDay, sameDay } from '../../lib/dates'
import type { Entry } from '../calendar/api'
import type { Task } from '../tasks/api'

export type TodayItem = { kind: 'task'; at: string; task: Task } | { kind: 'entry'; at: string; entry: Entry }

/** What is still ahead today, tasks and content together in the order the day will happen. */
export function todayItems(tasks: Task[], entries: Entry[], now: Date): TodayItem[] {
  return [
    ...tasks.flatMap((task): TodayItem[] => (task.dueAt && new Date(task.dueAt) >= now && sameDay(new Date(task.dueAt), now) ? [{ kind: 'task', at: task.dueAt, task }] : [])),
    ...entries.flatMap((entry): TodayItem[] =>
      sameDay(new Date(entry.scheduledAt), now) && entry.status !== 'CANCELLED' && (entry.status === 'PUBLISHED' || new Date(entry.scheduledAt) >= now)
        ? [{ kind: 'entry', at: entry.scheduledAt, entry }]
        : [],
    ),
  ].sort((a, b) => Date.parse(a.at) - Date.parse(b.at))
}

/** Unpublished content in the next 14 days with its number of open tasks. */
export function inProduction(entries: Entry[], openTasks: Task[], now: Date) {
  const until = endOfDay(addDays(now, 14))
  return entries
    .filter((entry) => (entry.status === 'PLANNED' || entry.status === 'READY') && new Date(entry.scheduledAt) >= now && new Date(entry.scheduledAt) <= until)
    .map((entry) => ({ entry, openTasks: openTasks.filter((task) => task.calendarEntryId === entry.id).length }))
}

export function summary(tasksLeft: number, overdue: number, pending: number) {
  const plural = (n: number) => `${n} ${n === 1 ? 'task' : 'tasks'}`
  if (!pending) return 'No open tasks.'
  const today = tasksLeft ? `${plural(tasksLeft)} left today` : 'Nothing due today'
  return `${today}${overdue ? `, ${overdue} overdue` : ''}. ${plural(pending)} open in all.`
}
