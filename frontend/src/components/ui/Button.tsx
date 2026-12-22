import { Slot } from 'radix-ui'
import type { ComponentProps } from 'react'
import { cx } from '../../lib/cx'

const base =
  'relative inline-flex shrink-0 items-center justify-center gap-2 rounded-md font-medium whitespace-nowrap transition-colors duration-[120ms] active:translate-y-px disabled:pointer-events-none disabled:opacity-55 [&_svg]:size-4 [&_svg]:shrink-0'
const variants = {
  primary: 'bg-action text-white hover:bg-action-hover',
  secondary: 'border border-line-strong bg-white text-ink hover:bg-sunk',
  quiet: 'text-ink hover:bg-sunk',
  danger: 'bg-danger text-white hover:bg-ink',
}
/* Small buttons grow to a comfortable size on touch screens. */
const sizes = {
  sm: 'h-8 px-2.5 text-small pointer-coarse:h-11',
  md: 'h-10 px-4 text-ui pointer-coarse:h-11',
  lg: 'h-12 px-6 text-read',
}

interface Props extends ComponentProps<'button'> {
  variant?: keyof typeof variants
  size?: keyof typeof sizes
  busy?: boolean
  asChild?: boolean
}

export function Button({ variant = 'secondary', size = 'md', busy, asChild, className, children, disabled, ...rest }: Props) {
  const classes = cx(base, variants[variant], sizes[size], className)
  if (asChild) {
    return (
      <Slot.Root className={classes} {...rest}>
        {children}
      </Slot.Root>
    )
  }
  return (
    <button type="button" className={classes} disabled={disabled || busy} aria-busy={busy || undefined} {...rest}>
      {busy && (
        <span className="absolute inset-0 grid place-items-center">
          <span className="size-4 animate-spin rounded-full border-2 border-dotted border-current" />
        </span>
      )}
      <span className={cx('inline-flex items-center gap-2', busy && 'invisible')}>{children}</span>
    </button>
  )
}

export function IconButton({ label, className, ...rest }: ComponentProps<'button'> & { label: string }) {
  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      className={cx(
        'inline-grid size-8 shrink-0 place-items-center rounded-md text-ink-muted transition-colors hover:bg-sunk hover:text-ink disabled:opacity-40 pointer-coarse:size-11 [&_svg]:size-[18px]',
        className,
      )}
      {...rest}
    />
  )
}
