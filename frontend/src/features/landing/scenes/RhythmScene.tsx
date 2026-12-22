import { motion, useTransform, type MotionValue } from 'motion/react'
import { Status, type Mark } from '../../../components/ui/StatusMark'
import { At, SceneTitle, type SceneProps } from './kit'

/** Swaps the dotted mark for the settled one as the week goes by. */
function Settling({ t, at, mark, label }: { t: MotionValue<number>; at: number; mark: Mark; label: string }) {
  const settled = useTransform(t, [at, at + 0.06], [0, 1])
  const loose = useTransform(settled, (v) => 1 - v)
  return (
    <span className="relative block text-[0.95em]">
      <motion.span style={{ opacity: loose }} className="absolute inset-0">
        <Status mark="loose" label="Planned" />
      </motion.span>
      <motion.span style={{ opacity: settled }} className="block">
        <Status mark={mark} label={label} />
      </motion.span>
    </span>
  )
}

export function RhythmScene({ t }: SceneProps) {
  const today = useTransform(t, [0.35, 0.66], ['0%', '200%'])
  return (
    <>
      <SceneTitle tabs={['Day', 'Week']} active="Week">
        This week
      </SceneTitle>
      <motion.div style={{ y: today }} className="absolute inset-x-[2.5%] top-[16%] h-[20%] rounded-md bg-mustard-soft" />
      {[
        { day: 'Mon', top: 18, at: 0.38, mark: 'done' as const, label: 'Published' },
        { day: 'Tue', top: 38, at: 0.5, mark: 'ready' as const, label: 'Ready' },
        { day: 'Fri', top: 78, at: 2, mark: 'ready' as const, label: 'Ready' },
      ].map((row) => (
        <div key={row.day} className="absolute inset-x-[5%]" style={{ top: `${row.top}%` }}>
          <span className="absolute left-0">{row.day}</span>
          <span className="absolute left-[60%]">
            <Settling t={t} {...row} />
          </span>
        </div>
      ))}
      <div className="absolute inset-x-[5%] top-[58%]">
        <strong className="absolute left-0">Thu</strong>
        <div className="absolute left-[60%] grid gap-[0.35em] text-[0.95em]">
          <Status mark="done" label="Script" />
          <Status mark="progress" label="Record" />
          <Status mark="loose" label="Edit" />
        </div>
      </div>
      <At t={t} at={0.6} className="absolute top-[47%] right-[4%] -rotate-3 font-hand text-[1.5em] text-link">
        just this today
      </At>
    </>
  )
}
