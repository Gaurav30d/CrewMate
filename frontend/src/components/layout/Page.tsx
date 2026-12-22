import type { ReactNode } from 'react'
import { cx } from '../../lib/cx'
import { usePageTitle } from '../../lib/usePageTitle'

const widths = { read: 'max-w-[720px]', list: 'max-w-[960px]', wide: 'max-w-none' }

interface Props {
  title: string
  /** Shown instead of the title, for example a greeting. */
  heading?: ReactNode
  intro?: ReactNode
  actions?: ReactNode
  width?: keyof typeof widths
  panel?: ReactNode
  children: ReactNode
}

/** Every workspace page: one left edge, one title style, optional side panel. */
export function Page({ title, heading, intro, actions, width = 'list', panel, children }: Props) {
  usePageTitle(title)
  return (
    <div className="flex min-w-0 flex-1 animate-fade">
      <main id="main" tabIndex={-1} className="min-w-0 flex-1 px-4 pt-6 pb-28 outline-none sm:px-8 lg:px-12 lg:pt-10 lg:pb-16">
        <div className={cx(widths[width])}>
          <header className="mb-6 flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
            <div className="min-w-0">
              <h1 className="text-title">{heading ?? title}</h1>
              {intro && <div className="mt-1 max-w-prose text-ink-muted">{intro}</div>}
            </div>
            {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
          </header>
          {children}
        </div>
      </main>
      {panel}
    </div>
  )
}

export function Section({ title, aside, children, className }: { title: string; aside?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={cx('mt-9 first:mt-0', className)}>
      <div className="flex items-baseline justify-between gap-4 border-b border-line pb-2">
        <h2 className="text-section">{title}</h2>
        {aside && <div className="text-small text-ink-muted">{aside}</div>}
      </div>
      {children}
    </section>
  )
}
