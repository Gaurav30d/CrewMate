import { motion, useTransform } from 'motion/react'
import { At, SceneTitle, type SceneProps } from './kit'

/** The line has no numbers on purpose: it is an illustration, not a result anyone was promised. */
export function GrowthScene({ t }: SceneProps) {
  const clipPath = useTransform(t, [0.3, 0.6], ['inset(-5% 100% -5% 0)', 'inset(-5% 0% -5% 0)'])
  return (
    <>
      <SceneTitle tabs={['Views', 'Watch time', 'Subscribers']} active="Watch time">
        Analytics
      </SceneTitle>
      <svg viewBox="0 0 300 100" preserveAspectRatio="none" fill="none" className="absolute top-[18%] left-[5%] h-[40%] w-[90%]">
        {[2, 50, 98].map((y) => (
          <path key={y} d={`M0 ${y}H300`} stroke="var(--color-line)" vectorEffect="non-scaling-stroke" />
        ))}
        <motion.path style={{ clipPath }} d="M0 82C30 78 48 66 78 70S128 58 152 50s52-3 74-24 48-10 74-20" stroke="var(--color-terracotta)" strokeWidth="3" strokeLinecap="round" vectorEffect="non-scaling-stroke" />
      </svg>
      <At t={t} at={0.5} className="absolute top-[64%] left-[45%] w-[50%]">
        <p className="font-semibold">Performance Coach</p>
        <p>Open with the confession again. Try telling it in two parts.</p>
      </At>
      <At t={t} at={0.62} className="absolute right-[5%] bottom-[5%] left-[45%] flex items-center gap-[0.8em]">
        <span className="slip w-[48%] border-2 border-dotted border-mustard-ink bg-mustard-soft px-[0.8em] py-[0.5em] text-mustard-ink">Part two…</span>
        <span className="font-hand text-[1.25em] leading-none whitespace-nowrap text-link">and round we go</span>
      </At>
    </>
  )
}
