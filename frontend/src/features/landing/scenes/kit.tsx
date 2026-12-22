import { motion, useTransform, type MotionValue } from 'motion/react'
import type { ReactNode } from 'react'
import { cx } from '../../../lib/cx'

export interface SceneProps {
  /** Progress inside this chapter: 0 when it starts, 0.7 when everything has settled. */
  t: MotionValue<number>
}

/** Appears at a point in the chapter, rising slightly into place. */
export function At({ t, at, className, children }: SceneProps & { at: number; className?: string; children: ReactNode }) {
  const opacity = useTransform(t, [at, at + 0.12], [0, 1])
  const y = useTransform(t, [at, at + 0.12], [10, 0])
  return (
    <motion.div style={{ opacity, y }} className={className}>
      {children}
    </motion.div>
  )
}

export const SceneTitle = ({ children, tabs, active }: { children: string; tabs?: string[]; active?: string }) => (
  <div className="absolute inset-x-[5%] top-[5%] flex items-baseline justify-between gap-4 border-b border-line pb-[1.8%]">
    <span className="font-display text-[1.2em] font-semibold">{children}</span>
    <span className="flex gap-[1em] text-[0.9em] text-ink-muted">
      {tabs?.map((tab) => (
        <span key={tab} className={cx(tab === active ? 'font-semibold text-ink' : 'max-sm:hidden')}>
          {tab}
        </span>
      ))}
    </span>
  </div>
)
