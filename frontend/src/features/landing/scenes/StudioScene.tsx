import { motion, useTransform } from 'motion/react'
import { Arrow } from '../../../components/doodles/Doodles'
import { At, SceneTitle, type SceneProps } from './kit'

const hooks = [
  { text: 'I filmed twelve videos in a day and hated all of them.', angle: 'Confession' },
  { text: 'Batch filming saves time. Here’s what it cost me.', angle: 'Trade-off' },
  { text: 'What if one good take a day is enough?', angle: 'Question' },
]

export function StudioScene({ t }: SceneProps) {
  const pathLength = useTransform(t, [0.58, 0.7], [0, 1])
  return (
    <>
      <SceneTitle tabs={['Ideas', 'Hooks', 'Script', 'Repurpose']} active="Hooks">
        AI Studio
      </SceneTitle>
      <div className="absolute top-[20%] right-[5%] left-[46%]">
        {hooks.map((hook, i) => (
          <At key={hook.angle} t={t} at={0.32 + i * 0.09} className="relative border-b border-line py-[4.5%]">
            <p className="font-medium">“{hook.text}”</p>
            <p className="text-[0.88em] text-ink-muted">{hook.angle}</p>
            {i === 0 && (
              <svg viewBox="0 0 200 80" preserveAspectRatio="none" fill="none" className="absolute -top-[8%] -left-[5%] h-[116%] w-[110%]">
                <motion.path style={{ pathLength }} stroke="var(--color-terracotta)" strokeWidth="3" strokeLinecap="round" d="M58 9C18 13 3 28 5 44c3 22 46 31 98 30 58-1 93-15 92-37C194 14 146 3 92 6 66 7 44 12 31 20" />
              </svg>
            )}
          </At>
        ))}
      </div>
      <At t={t} at={0.6} className="absolute top-[58%] left-[5%] w-[36%] text-link">
        <span className="font-hand text-[1.5em] leading-tight">you’d actually say this</span>
        <Arrow className="mt-1 ml-[45%] w-[34%] -rotate-[38deg]" />
      </At>
    </>
  )
}
