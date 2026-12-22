import { describe, expect, it } from 'vitest'
import type { Task } from './api'
import { groupTasks } from './grouping'
import { emptyTask, toTaskForm, toTaskRequest, validateTask } from './taskForm'

const now = new Date(2026, 11, 22, 12)
const task = (id: string, due: Date | null, extra: Partial<Task> = {}) =>
  ({ id, title: id, description: null, taskType: 'OTHER', priority: 'MEDIUM', status: 'TODO', calendarEntryId: null, reminderAt: null, dueAt: due?.toISOString() ?? null, ...extra }) as Task

describe('groupTasks', () => {
  it('sorts tasks into the groups a person plans by', () => {
    const groups = groupTasks([task('late', new Date(2026, 11, 22, 11)), task('today', new Date(2026, 11, 22, 23)), task('sunday', new Date(2026, 11, 27, 23)), task('monday', new Date(2026, 11, 28, 0)), task('someday', null)], now)
    expect(groups.map((g) => [g.name, g.tasks[0].id])).toEqual([['Overdue', 'late'], ['Today', 'today'], ['This week', 'sunday'], ['Later', 'monday'], ['No date', 'someday']])
  })
})

describe('task form', () => {
  it('needs a title and a reminder before the due time', () => {
    expect(validateTask({ ...emptyTask, title: ' ', dueAt: '2026-12-22T10:00', reminderAt: '2026-12-22T11:00' })).toHaveProperty('title')
    expect(validateTask({ ...emptyTask, title: 'x', dueAt: '2026-12-22T10:00', reminderAt: '2026-12-22T11:00' })).toHaveProperty('reminderAt')
    expect(validateTask({ ...emptyTask, title: 'x', dueAt: '2026-12-22T10:00', reminderAt: '2026-12-22T09:00' })).toEqual({})
  })
  it('sends every field, and leaves untouched times exactly as they were', () => {
    const reminderAt = '2026-12-22T09:00:41.123Z'
    const original = task('edit', now, { reminderAt, calendarEntryId: 'entry-1' })
    expect(toTaskRequest({ ...toTaskForm(original), title: 'Edit the vlog' }, original)).toEqual({
      title: 'Edit the vlog', description: null, taskType: 'OTHER', priority: 'MEDIUM', status: 'TODO', calendarEntryId: 'entry-1', dueAt: now.toISOString(), reminderAt,
    })
  })
})
