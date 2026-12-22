import { fromLocalInput, toLocalInput } from '../../lib/dates'
import type { Task, TaskPriority, TaskRequest, TaskStatus, TaskType } from './api'

export interface TaskFormValue {
  title: string
  description: string
  taskType: TaskType
  priority: TaskPriority
  status: TaskStatus
  calendarEntryId: string
  dueAt: string
  reminderAt: string
}

export const emptyTask: TaskFormValue = { title: '', description: '', taskType: 'OTHER', priority: 'MEDIUM', status: 'TODO', calendarEntryId: '', dueAt: '', reminderAt: '' }

export const toTaskForm = (task: Task): TaskFormValue => ({
  title: task.title,
  description: task.description ?? '',
  taskType: task.taskType,
  priority: task.priority,
  status: task.status,
  calendarEntryId: task.calendarEntryId ?? '',
  dueAt: toLocalInput(task.dueAt),
  reminderAt: toLocalInput(task.reminderAt),
})

export function validateTask(value: TaskFormValue): Partial<Record<keyof TaskFormValue, string>> {
  const errors: Partial<Record<keyof TaskFormValue, string>> = {}
  if (!value.title.trim()) errors.title = 'Give the task a title.'
  if (value.reminderAt && value.dueAt && new Date(value.reminderAt) > new Date(value.dueAt)) {
    errors.reminderAt = 'The reminder must come before the due time.'
  }
  return errors
}

export function toTaskRequest(value: TaskFormValue, original?: Task): TaskRequest {
  // Inputs have no seconds. Sending an untouched time back rounded would count as a change and repeat the reminder.
  const instant = (input: string, before: string | null | undefined) => (before && input === toLocalInput(before) ? before : fromLocalInput(input))
  return {
    title: value.title.trim(),
    description: value.description.trim() || null,
    taskType: value.taskType,
    priority: value.priority,
    status: value.status,
    calendarEntryId: value.calendarEntryId || null,
    dueAt: instant(value.dueAt, original?.dueAt),
    reminderAt: instant(value.reminderAt, original?.reminderAt),
  }
}
