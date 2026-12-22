import { motion, useTransform, type MotionValue } from 'motion/react'
import { Arrow, Ring } from '../../components/doodles/Doodles'
import { cx } from '../../lib/cx'
import { alongStops, ease, slips, stops, type Slip } from './chapters'
import { GrowthScene } from './scenes/GrowthScene'
import { MakingScene } from './scenes/MakingScene'
import { RhythmScene } from './scenes/RhythmScene'
import { StudioScene } from './scenes/StudioScene'
import { VaultScene } from './scenes/VaultScene'

const scenes = [VaultScene, StudioScene, MakingScene, RhythmScene, GrowthScene]

function Slot({ slip, p }: { slip: Slip; p: MotionValue<number> }) {
  // The wrapper is as large as the desk, so percentages move it by the desk's own size using transforms alone.
  const x = useTransform(p, stops, alongStops(slip.states.map((s) => `${s[0]}%`)), { ease })
  const y = useTransform(p, stops, alongStops(slip.states.map((s) => `${s[1]}%`)), { ease })
  const rotate = useTransform(p, stops, alongStops(slip.states.map((s) => s[2])), { ease })
  const opacity = useTransform(p, stops, alongStops(slip.states.map((s) => s[3])), { ease })
  return (
    <motion.div style={{ x, y, opacity }} className={cx('pointer-events-none absolute inset-0', slip.hero && 'z-10')}>
      <motion.p style={{ rotate }} className={cx('slip w-[31%] px-[0.9em] py-[0.75em] leading-snug', slip.hero ? 'bg-mustard font-semibold' : 'bg-mustard-soft')}>
        {slip.text}
      </motion.p>
    </motion.div>
  )
}

function Scene({ index, p }: { index: number; p: MotionValue<number> }) {
  const last = index === scenes.length - 1
  const opacity = useTransform(p, last ? [index + 0.25, index + 0.6] : [index + 0.25, index + 0.6, index + 1, index + 1.3], last ? [0, 1] : [0, 1, 1, 0])
  const local = useTransform(p, (value) => value - index)
  const Content = scenes[index]
  return (
    <motion.div style={{ opacity }} className="absolute inset-[5%] overflow-hidden rounded-lg border border-line bg-surface">
      <Content t={local} />
    </motion.div>
  )
}

/** Notes in the margin while the ideas are still loose. */
function LooseNotes({ p }: { p: MotionValue<number> }) {
  const opacity = useTransform(p, [0.05, 0.3], [1, 0])
  return (
    <motion.div style={{ opacity }} className="absolute inset-0 text-link">
      <Ring className="absolute top-[35%] left-[31%] h-[24%] w-[40%] -rotate-3 text-terracotta" />
      <span className="absolute top-[27%] left-[72%] rotate-3 font-hand text-[1.6em] leading-none">don’t lose this one</span>
      <Arrow className="absolute top-[34%] left-[73%] w-[9%] rotate-[150deg]" />
      <span className="absolute top-[27%] left-[7%] -rotate-6 font-hand text-[1.35em]">maybe a series?</span>
      <span className="absolute top-[91%] left-[70%] font-hand text-[1.35em]">ask people first</span>
    </motion.div>
  )
}

/** Pictures only: every fact here is also in the chapter text, so the desk is hidden from assistive technology. */
export function Desk({ p, className }: { p: MotionValue<number>; className?: string }) {
  return (
    <div aria-hidden="true" inert className={cx('relative overflow-hidden rounded-[20px] bg-sunk select-none', className)}>
      {scenes.map((_, index) => (
        <Scene key={index} index={index} p={p} />
      ))}
      <LooseNotes p={p} />
      {slips.map((slip) => (
        <Slot key={slip.text} slip={slip} p={p} />
      ))}
    </div>
  )
}
