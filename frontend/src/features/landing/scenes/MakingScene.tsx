import { motion, useTransform } from 'motion/react'
import { At, SceneTitle, type SceneProps } from './kit'

const script = [
  { label: 'Opening', text: 'I filmed twelve videos in a day and hated all of them.' },
  { label: 'Turn', text: 'By take nine I was reading, not talking.' },
  { label: 'Close', text: 'One idea, one day, one take you like.' },
]
const shapes = ['YouTube Short', 'Instagram Reel', 'LinkedIn post']

export function MakingScene({ t }: SceneProps) {
  const clipPath = useTransform(t, [0.48, 0.62], ['inset(0 50% 0 0)', 'inset(0 37% 0 0)'])
  return (
    <>
      <SceneTitle tabs={['Draft kept as you type']}>Script</SceneTitle>
      <div className="absolute top-[19%] left-[5%] w-[52%]">
        {script.map((section, i) => (
          <At key={section.label} t={t} at={0.28 + i * 0.09} className="mb-[7%]">
            <p className="font-semibold">{section.label}</p>
            <p>{section.text}</p>
          </At>
        ))}
      </div>
      <motion.svg style={{ clipPath }} viewBox="0 0 100 100" preserveAspectRatio="none" fill="none" className="absolute inset-0 size-full">
        {[53, 68, 83].map((y) => (
          <path key={y} vectorEffect="non-scaling-stroke" stroke="var(--color-terracotta)" strokeWidth="2.5" strokeLinecap="round" d={`M50 80 C56 80 55 ${y} 62 ${y}`} />
        ))}
      </motion.svg>
      <div className="absolute top-[46%] right-[4%] bottom-[8%] left-[63%] flex flex-col justify-between">
        {shapes.map((shape, i) => (
          <At key={shape} t={t} at={0.54 + i * 0.05} className="grid h-[28%] content-center rounded-md border border-line-strong bg-white px-[0.8em] leading-tight">
            {shape}
          </At>
        ))}
      </div>
      <At t={t} at={0.62} className="absolute bottom-[6%] left-[6%] font-hand text-[1.3em] sm:text-[1.5em] text-link">
        same story, new shape
      </At>
    </>
  )
}
