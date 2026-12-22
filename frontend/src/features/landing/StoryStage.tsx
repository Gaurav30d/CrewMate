import { motion, useMotionValueEvent, useScroll, useTransform, type MotionValue } from 'motion/react'
import { useRef, useState } from 'react'
import { cx } from '../../lib/cx'
import { chapters, ease, MOVE } from './chapters'
import { Desk } from './Desk'

/** How far into its unit a chapter takes over from the one before. */
const ARRIVE = 0.3
const PATH = 'M4 22 C100 -10 150 54 250 22 S400 -8 500 22 S650 52 750 22 S900 -6 996 22'
/** Chapters 3 and 5 put the desk on the left, so the page doesn't repeat one composition. */
const flipped = (index: number) => index === 2 || index === 4

function Copy({ index, p }: { index: number; p: MotionValue<number> }) {
  const last = index === chapters.length - 1
  const enter = index === 0 ? [-1, -0.5] : flipped(index) ? [index + 0.42, index + 0.64] : [index + 0.3, index + 0.56]
  const range = last ? enter : [...enter, index + 0.98, index + 1.16]
  const opacity = useTransform(p, range, last ? [0, 1] : [0, 1, 1, 0])
  const y = useTransform(p, range, last ? [36, 0] : [36, 0, 0, -28])
  const { title, text } = chapters[index]
  const Heading = index === 0 ? 'h1' : 'h2'
  return (
    <motion.div style={{ opacity, y }} className={cx('absolute top-1/2 w-[34%]', flipped(index) ? 'right-0' : 'left-0')}>
      <div className="-translate-y-1/2">
        <Heading className="text-[clamp(2.75rem,4.9vw,5.25rem)] leading-none tracking-[-0.035em]">{title}</Heading>
        <p className="mt-6 max-w-[34ch] text-lg leading-relaxed text-ink-muted">{text}</p>
      </div>
    </motion.div>
  )
}

/** A tall section with one pinned screen inside. A single scroll value drives it; React does not re-render per frame. */
export function StoryStage() {
  const section = useRef<HTMLElement>(null)
  const { scrollYProgress } = useScroll({ target: section, offset: ['start start', 'end end'] })
  const p = useTransform(scrollYProgress, [0, 1], [0, chapters.length])
  const [current, setCurrent] = useState(0)
  useMotionValueEvent(p, 'change', (value) => setCurrent(Math.max(0, Math.min(chapters.length - 1, Math.floor(value - ARRIVE)))))

  const deskX = useTransform(p, [0, 2, 2 + MOVE, 3, 3 + MOVE, 4, 4 + MOVE, 5], ['0%', '0%', '-65%', '-65%', '0%', '0%', '-65%', '-65%'], { ease })
  // Clipping, rather than a dashed path: dashes misplace themselves once the drawing is stretched to the page width.
  const drawn = useTransform(p, [0, ...chapters.slice(1).map((_, i) => i + 1 + ARRIVE)], ['0%', '25%', '50%', '75%', '100%'])

  return (
    <section ref={section} aria-label="How CrewMate works" className="relative" style={{ height: `${(chapters.length + 1) * 100}vh` }}>
      {chapters.map((chapter, index) => (
        <span key={chapter.title} id={`chapter-${index + 1}`} className="absolute" style={{ top: index ? `${(index + 0.8) * 100}vh` : 0 }} />
      ))}
      <div className="sticky top-0 h-svh overflow-hidden px-[5vw] pt-20 pb-24">
        <div className="relative mx-auto h-full max-w-[1320px]">
          {chapters.map((chapter, index) => (
            <Copy key={chapter.title} index={index} p={p} />
          ))}
          <motion.div style={{ x: deskX }} className="absolute inset-y-0 right-0 grid w-[60.6%] items-center">
            <Desk p={p} className="aspect-[4/3] max-h-full w-full text-[clamp(0.8125rem,1.15vw,1.0625rem)]" />
          </motion.div>
        </div>
        <nav aria-label="Chapters" className="absolute inset-x-[5vw] bottom-4 mx-auto h-16 max-w-[1320px]">
          <svg viewBox="0 0 1000 44" preserveAspectRatio="none" fill="none" aria-hidden="true" className="absolute inset-x-0 top-2.5 h-11 w-full">
            <path d={PATH} vectorEffect="non-scaling-stroke" stroke="var(--color-line-strong)" strokeWidth="3" strokeLinecap="round" strokeDasharray="0.1 9" />
          </svg>
          <motion.div style={{ width: drawn }} aria-hidden="true" className="absolute top-2.5 left-0 h-11 overflow-hidden">
            <svg viewBox="0 0 1000 44" preserveAspectRatio="none" fill="none" className="h-11 w-[min(90vw,1320px)]">
              <path d={PATH} vectorEffect="non-scaling-stroke" stroke="var(--color-terracotta)" strokeWidth="4" strokeLinecap="round" />
            </svg>
          </motion.div>
          <ol className="relative flex h-full items-center justify-between">
            {chapters.map((chapter, index) => (
              <li key={chapter.title}>
                <a
                  href={`#chapter-${index + 1}`}
                  aria-label={`Chapter ${index + 1}: ${chapter.title}`}
                  aria-current={current === index ? 'step' : undefined}
                  className={cx(
                    'grid size-11 place-items-center rounded-[52%_48%_55%_45%/47%_55%_45%_53%] border-2 font-display text-lg font-semibold transition-colors duration-200',
                    index < current && 'border-terracotta bg-terracotta',
                    index === current && 'border-terracotta bg-paper',
                    index > current && 'border-dotted border-line-strong bg-paper text-ink-muted hover:border-ink hover:text-ink',
                  )}
                >
                  {index + 1}
                </a>
              </li>
            ))}
          </ol>
        </nav>
      </div>
    </section>
  )
}
