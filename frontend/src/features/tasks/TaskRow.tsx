import { Ellipsis } from 'lucide-react'
import { motion } from 'motion/react'
import { Link, useNavigate } from 'react-router-dom'
import { IconButton } from '../../components/ui/Button'
import { Menu } from '../../components/ui/Menu'
import { StatusMark } from '../../components/ui/StatusMark'
import { cx } from '../../lib/cx'
import { relativeDateTime } from '../../lib/dates'
import { taskMark, taskTypeLabel, type Task } from './api'
import { useTaskStatus } from './useTaskStatus'

export function TaskRow({ task, now, entryTitle, selected, time }: { task: Task; now: Date; entryTitle?: string; selected?: boolean; time?: string }) {
  const { change, pending } = useTaskStatus()
  const navigate = useNavigate()
  // Show the new state at once; the list settles when the server answers.
  const shown = { ...task, status: pending?.status ?? task.status }
  const { mark, label } = taskMark(shown, now)
  const done = shown.status === 'COMPLETED'
  const meta = [
    mark === 'overdue' && label,
    mark === 'progress' && label,
    taskTypeLabel(task.taskType),
    task.priority === 'HIGH' && 'High priority',
    !time && task.dueAt && relativeDateTime(task.dueAt, now),
    entryTitle && `for “${entryTitle}”`,
  ].filter(Boolean)
  return (
    <motion.li layout="position" exit={{ opacity: 0 }} transition={{ duration: 0.2 }} className={cx('flex items-start gap-1 border-b border-line py-1.5', selected && 'bg-sunk')}>
      {time && <time className="w-12 shrink-0 pt-[7px] text-ink-muted pointer-coarse:pt-3">{time}</time>}
      <button
        type="button"
        disabled={!!pending}
        onClick={() => void change(task, done ? 'TODO' : 'COMPLETED')}
        aria-label={done ? `Reopen ${task.title}` : `Complete ${task.title}`}
        title={done ? 'Reopen' : 'Mark as completed'}
        className="grid size-9 shrink-0 place-items-center rounded-md hover:bg-sunk pointer-coarse:size-11"
      >
        <motion.span key={mark} initial={{ scale: 0.6 }} animate={{ scale: 1 }} transition={{ duration: 0.24 }}>
          <StatusMark mark={mark} />
        </motion.span>
      </button>
      <Link to={`/app/tasks/${task.id}`} className="min-w-0 flex-1 rounded-sm py-[7px] pointer-coarse:py-2.5">
        <span className={cx('block font-medium break-words', done && 'text-ink-muted line-through')}>{task.title}</span>
        <span className={cx('block text-small text-ink-muted', mark === 'overdue' && 'text-danger')}>{meta.join(' · ')}</span>
      </Link>
      <Menu
        trigger={
          <IconButton label={`More for ${task.title}`} className="mt-0.5">
            <Ellipsis />
          </IconButton>
        }
        actions={[
          { label: 'Open', onSelect: () => navigate(`/app/tasks/${task.id}`) },
          ...(task.status !== 'IN_PROGRESS' ? [{ label: 'Mark as in progress', onSelect: () => void change(task, 'IN_PROGRESS') }] : []),
          ...(task.status !== 'TODO' ? [{ label: 'Mark as to do', onSelect: () => void change(task, 'TODO') }] : []),
          ...(task.status !== 'COMPLETED' ? [{ label: 'Mark as completed', onSelect: () => void change(task, 'COMPLETED') }] : []),
        ]}
      />
    </motion.li>
  )
}
