import { Link } from 'react-router-dom'
import { StatusMark } from '../../components/ui/StatusMark'
import { cx } from '../../lib/cx'
import { formatDay, formatTime, sameDay } from '../../lib/dates'
import { taskMark, taskTypeLabel, type Task } from '../tasks/api'
import { entryMark, type Entry } from './api'

/** The week as a list. Phones get this instead of a squeezed grid. */
export function AgendaView({ days, entries, tasks, now, search, onCreate }: { days: Date[]; entries: Entry[]; tasks: Task[]; now: Date; search: string; onCreate: (at: Date) => void }) {
  return (
    <div>
      {days.map((day) => {
        const today = sameDay(day, now)
        const rows = [
          ...entries.filter((e) => sameDay(new Date(e.scheduledAt), day)).map((entry) => ({
            id: entry.id, at: entry.scheduledAt, title: entry.title, to: `/app/calendar/${entry.id}${search}`, ...entryMark(entry, now), kind: entry.platform ?? 'Content', isTask: false,
          })),
          ...tasks.filter((t) => t.dueAt && sameDay(new Date(t.dueAt), day)).map((task) => ({
            id: task.id, at: task.dueAt!, title: task.title, to: `/app/tasks/${task.id}`, ...taskMark(task, now), kind: `${taskTypeLabel(task.taskType)} task`, isTask: true,
          })),
        ].sort((a, b) => Date.parse(a.at) - Date.parse(b.at))
        return (
          <section key={day.getTime()} className={cx('-mx-2 rounded-md border-b border-line px-2 py-3', today && 'bg-mustard-soft')}>
            <div className="flex items-center justify-between">
              <h2 className="font-body text-ui font-semibold">
                {formatDay(day)}
                {today && <span className="font-normal"> · Today</span>}
              </h2>
              <button type="button" onClick={() => onCreate(new Date(day.getFullYear(), day.getMonth(), day.getDate(), 18))} aria-label={`Schedule on ${formatDay(day)}`} className="min-h-9 rounded-sm px-2 text-link pointer-coarse:min-h-11">
                Schedule
              </button>
            </div>
            <ul>
              {rows.map((row) => (
                <li key={row.id}>
                  <Link to={row.to} className="flex items-start gap-3 rounded-sm py-2">
                    <time className="w-11 shrink-0 text-ink-muted">{formatTime(row.at)}</time>
                    <StatusMark mark={row.mark} className="mt-0.5" />
                    <span className="min-w-0 flex-1">
                      <span className={cx('block break-words', !row.isTask && 'font-medium')}>{row.title}</span>
                      <span className="block text-small text-ink-muted">
                        {row.label} · {row.kind}
                      </span>
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          </section>
        )
      })}
    </div>
  )
}
