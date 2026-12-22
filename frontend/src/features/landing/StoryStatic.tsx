import { animate, useInView, useMotionValue, useReducedMotion } from 'motion/react'
import { useEffect, useRef } from 'react'
import { cx } from '../../lib/cx'
import { chapters } from './chapters'
import { Desk } from './Desk'

/** One chapter in normal page flow. It plays once when it comes into view, or simply shows its end with reduced motion. */
function Chapter({ index }: { index: number }) {
  const { title, text } = chapters[index]
  const reduced = useReducedMotion()
  const desk = useRef<HTMLDivElement>(null)
  const inView = useInView(desk, { once: true, amount: 0.55 })
  const settled = index + 0.9
  const p = useMotionValue(reduced ? settled : index === 0 ? 0 : index + 0.2)
  useEffect(() => {
    if (reduced) {
      p.set(settled)
      return
    }
    if (!inView) return
    const controls = animate(p, settled, { duration: 2.2, delay: index === 0 ? 1.1 : 0.1, ease: 'linear' })
    return () => controls.stop()
  }, [inView, p, reduced, settled, index])
  const Heading = index === 0 ? 'h1' : 'h2'
  return (
    <section id={`chapter-${index + 1}`} className="relative grid scroll-mt-14 items-center gap-7 py-10 pl-14 md:grid-cols-[minmax(0,2fr)_minmax(0,3fr)] md:gap-10 md:py-14">
      <span aria-hidden="true" className="absolute top-10 left-0 grid size-10 place-items-center rounded-[52%_48%_55%_45%/47%_55%_45%_53%] border-2 border-terracotta bg-paper font-display text-lg font-semibold md:top-14">
        {index + 1}
      </span>
      <div className={cx(index % 2 === 1 && 'md:order-2')}>
        <Heading className="text-[clamp(2.25rem,9vw,3.5rem)] leading-none tracking-[-0.03em]">{title}</Heading>
        <p className="mt-4 max-w-[38ch] text-read text-ink-muted">{text}</p>
      </div>
      <div ref={desk} className="max-md:-ml-14">
        <Desk p={p} className="aspect-[5/6] text-[13px] sm:aspect-[4/3] sm:text-[14px]" />
      </div>
    </section>
  )
}

export function StoryStatic() {
  return (
    <div className="relative mx-auto max-w-[1080px] px-4 pt-20 sm:px-8">
      <div aria-hidden="true" className="absolute top-24 bottom-10 left-[35px] border-l-[3px] border-dotted border-terracotta/60 sm:left-[51px]" />
      {chapters.map((chapter, index) => (
        <Chapter key={chapter.title} index={index} />
      ))}
    </div>
  )
}
