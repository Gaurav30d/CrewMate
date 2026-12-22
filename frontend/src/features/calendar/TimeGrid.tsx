import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { StatusMark } from '../../components/ui/StatusMark'
import { cx } from '../../lib/cx'
import { formatDay, formatTime, sameDay } from '../../lib/dates'
import { taskMark, type Task } from '../tasks/api'
import { entryMark, type Entry } from './api'
import { entryStyle } from './entryStyle'
import { ENTRY_HEIGHT, HOUR, minutesOf, placeEntries, timeAt } from './layout'

interface Props {
  days: Date[]
  entries: Entry[]
  tasks: Task[]
  now: Date
  selectedId?: string
  search: string
  onCreate: (at: Date) => void
  onMove: (entry: Entry, to: Date) => void
}

export function TimeGrid({ days, entries, tasks, now, selectedId, search, onCreate, onMove }: Props) {
  const scroller = useRef<HTMLDivElement>(null)
  const [dragging, setDragging] = useState<{ entry: Entry; grabY: number } | null>(null)
  const [dropDay, setDropDay] = useState<number | null>(null)

  useEffect(() => {
    if (scroller.current) scroller.current.scrollTop = 8 * HOUR - 12
  }, [])

  const columns = { gridTemplateColumns: `52px repeat(${days.length}, minmax(0, 1fr))` }
  return (
    <div className="overflow-hidden rounded-lg border border-line bg-white">
      <div className="grid border-b border-line pr-[var(--gutter,0px)]" style={columns}>
        <span />
        {days.map((day) => (
          <h2 key={day.getTime()} className={cx('border-l border-line px-2 py-2 font-body text-ui font-medium', sameDay(day, now) && 'bg-mustard-soft font-semibold')}>
            {formatDay(day)}
            {sameDay(day, now) && <span className="sr-only"> (today)</span>}
          </h2>
        ))}
        <span className="border-t border-line px-2 py-2 text-small text-ink-muted">Due</span>
        {days.map((day) => {
          const due = tasks.filter((task) => task.dueAt && sameDay(new Date(task.dueAt), day))
          return (
            <ul key={day.getTime()} className={cx('min-h-9 border-t border-l border-line p-1', sameDay(day, now) && 'bg-mustard-soft')}>
              {due.map((task) => {
                const { mark, label } = taskMark(task, now)
                return (
                  <li key={task.id}>
                    <Link to={`/app/tasks/${task.id}`} title={`${task.title}, ${label}`} className="flex items-center gap-1.5 rounded-sm px-1 py-0.5 text-small hover:bg-sunk">
                      <StatusMark mark={mark} className="size-3.5" />
                      <span className="truncate">{task.title}</span>
                      <span className="sr-only">, task, {label}</span>
                    </Link>
                  </li>
                )
              })}
            </ul>
          )
        })}
      </div>
      <div ref={scroller} tabIndex={0} aria-label="Hours of the day" role="region" className="relative max-h-[calc(100dvh-290px)] min-h-80 overflow-y-auto">
        <div className="grid" style={columns}>
          <div aria-hidden="true">
            {Array.from({ length: 24 }, (_, hour) => (
              <div key={hour} className="relative text-small text-ink-muted" style={{ height: HOUR }}>
                {hour > 0 && <span className="absolute -top-2.5 right-2">{String(hour).padStart(2, '0')}:00</span>}
              </div>
            ))}
          </div>
          {days.map((day, index) => (
            <div
              key={day.getTime()}
              className={cx('relative cursor-cell border-l border-line', sameDay(day, now) && 'bg-mustard-soft/35', dropDay === index && 'bg-sage-soft')}
              style={{ height: 24 * HOUR, backgroundImage: 'linear-gradient(var(--color-line) 1px, transparent 1px)', backgroundSize: `100% ${HOUR}px`, backgroundPositionY: '-1px' }}
              onClick={(event) => {
                if (event.target === event.currentTarget) onCreate(timeAt(day, event.nativeEvent.offsetY))
              }}
              onDragOver={(event) => {
                if (!dragging) return
                event.preventDefault()
                setDropDay(index)
              }}
              onDragLeave={() => setDropDay(null)}
              onDrop={(event) => {
                event.preventDefault()
                setDropDay(null)
                if (!dragging) return
                const y = event.clientY - event.currentTarget.getBoundingClientRect().top - dragging.grabY
                onMove(dragging.entry, timeAt(day, y + HOUR / 4))
                setDragging(null)
              }}
            >
              {sameDay(day, now) && (
                <div aria-hidden="true" className="pointer-events-none absolute inset-x-0 z-10 border-t-2 border-terracotta" style={{ top: (minutesOf(now) / 60) * HOUR }}>
                  <span className="absolute -top-[5px] -left-1 size-2 rounded-full bg-terracotta" />
                </div>
              )}
              {placeEntries(entries.filter((entry) => sameDay(new Date(entry.scheduledAt), day))).map(({ entry, top, lane, lanes }) => {
                const { label } = entryMark(entry, now)
                return (
                  <Link
                    key={entry.id}
                    to={`/app/calendar/${entry.id}${search}`}
                    draggable
                    onDragStart={(event) => {
                      event.dataTransfer.effectAllowed = 'move'
                      event.dataTransfer.setData('text/plain', entry.title)
                      setDragging({ entry, grabY: event.clientY - event.currentTarget.getBoundingClientRect().top })
                    }}
                    onDragEnd={() => {
                      setDragging(null)
                      setDropDay(null)
                    }}
                    title={`${formatTime(entry.scheduledAt)} ${entry.title}, ${label}`}
                    className={cx(
                      'absolute overflow-hidden rounded-sm border px-1.5 py-1 text-small transition-shadow hover:z-20 hover:shadow-float',
                      entryStyle(entry, now),
                      entry.id === selectedId && 'ring-2 ring-action',
                      dragging?.entry.id === entry.id && 'opacity-50',
                    )}
                    style={{ top: top + 1, height: ENTRY_HEIGHT, left: `calc(${(lane / lanes) * 100}% + 2px)`, width: `calc(${100 / lanes}% - 4px)` }}
                  >
                    <span className="block truncate font-medium">{entry.title}</span>
                    <span className="block truncate">
                      {formatTime(entry.scheduledAt)} {label}
                    </span>
                  </Link>
                )
              })}
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}
