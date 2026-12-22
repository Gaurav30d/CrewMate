import { addDays, endOfDay, startOfWeek } from '../../lib/dates'
import type { Task } from './api'

export type GroupName = 'Overdue' | 'Today' | 'This week' | 'Later' | 'No date'

/** Expects open tasks sorted by due time and keeps that order inside each group. */
export function groupTasks(tasks: Task[], now: Date): { name: GroupName; tasks: Task[] }[] {
  const today = endOfDay(now)
  const week = endOfDay(addDays(startOfWeek(now), 6))
  const nameOf = (task: Task): GroupName => {
    if (!task.dueAt) return 'No date'
    const due = new Date(task.dueAt)
    if (due < now) return 'Overdue'
    if (due <= today) return 'Today'
    return due <= week ? 'This week' : 'Later'
  }
  return (['Overdue', 'Today', 'This week', 'Later', 'No date'] as const)
    .map((name) => ({ name, tasks: tasks.filter((task) => nameOf(task) === name) }))
    .filter((group) => group.tasks.length)
}
