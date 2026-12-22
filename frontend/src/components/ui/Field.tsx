import { useId, type ComponentProps, type ReactNode } from 'react'
import { cx } from '../../lib/cx'

interface FieldProps {
  label: string
  hint?: ReactNode
  error?: string | null
  optional?: boolean
  /** Backend limit. The count appears once 80% is used. */
  limit?: number
  length?: number
  hideLabel?: boolean
  children: (ids: { id: string; 'aria-describedby'?: string; 'aria-invalid'?: boolean }) => ReactNode
}

export function Field({ label, hint, error, optional, limit, length = 0, hideLabel, children }: FieldProps) {
  const id = useId()
  const near = limit !== undefined && length >= limit * 0.8
  const described = [hint && `${id}-hint`, error && `${id}-error`, near && `${id}-count`].filter(Boolean).join(' ')
  return (
    <div>
      <label htmlFor={id} className={cx('mb-1.5 block font-medium', hideLabel && 'sr-only')}>
        {label}
        {optional && <span className="font-normal text-ink-muted"> (optional)</span>}
      </label>
      {children({ id, 'aria-describedby': described || undefined, 'aria-invalid': error ? true : undefined })}
      <div className="flex justify-between gap-3 text-small text-ink-muted">
        <div>
          {error && (
            <p id={`${id}-error`} className="mt-1 font-medium text-danger">
              {error}
            </p>
          )}
          {hint && !error && (
            <p id={`${id}-hint`} className="mt-1">
              {hint}
            </p>
          )}
        </div>
        {near && (
          <p id={`${id}-count`} className={cx('mt-1 shrink-0', length > limit && 'font-medium text-danger')}>
            {length.toLocaleString('en')} / {limit.toLocaleString('en')}
          </p>
        )}
      </div>
    </div>
  )
}

type Shared = Omit<FieldProps, 'children' | 'length'>
type TextProps = Shared & Omit<ComponentProps<'input'>, 'value' | 'onChange'> & { value: string; onValue: (value: string) => void }

export function TextField({ label, hint, error, optional, limit, hideLabel, value, onValue, className, ...rest }: TextProps) {
  return (
    <Field {...{ label, hint, error, optional, limit, hideLabel }} length={value.length}>
      {(ids) => <input {...ids} {...rest} className={cx('field', className)} value={value} onChange={(e) => onValue(e.target.value)} />}
    </Field>
  )
}

type AreaProps = Shared & Omit<ComponentProps<'textarea'>, 'value' | 'onChange'> & { value: string; onValue: (value: string) => void }

export function TextArea({ label, hint, error, optional, limit, hideLabel, value, onValue, className, rows = 3, ...rest }: AreaProps) {
  return (
    <Field {...{ label, hint, error, optional, limit, hideLabel }} length={value.length}>
      {(ids) => (
        <textarea
          {...ids}
          {...rest}
          rows={rows}
          className={cx('field field-sizing-content max-h-[60vh]', className)}
          // Content sizing ignores `rows`, so the starting height is set here.
          style={{ minHeight: `min(${rows * 1.5 + 1.1}rem, 60vh)` }}
          value={value}
          onChange={(e) => onValue(e.target.value)}
        />
      )}
    </Field>
  )
}

type SelectProps<T extends string> = Shared &
  Omit<ComponentProps<'select'>, 'value' | 'onChange'> & {
    value: T
    onValue: (value: T) => void
    options: { value: T; label: string }[]
  }

/** Native select: the most dependable choice for keyboards, screen readers and phones. */
export function Select<T extends string>({ label, hint, error, optional, hideLabel, value, onValue, options, className, ...rest }: SelectProps<T>) {
  return (
    <Field {...{ label, hint, error, optional, hideLabel }}>
      {(ids) => (
        <select {...ids} {...rest} className={cx('field', className)} value={value} onChange={(e) => onValue(e.target.value as T)}>
          {options.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
      )}
    </Field>
  )
}

export function Checkbox({ label, hint, className, ...rest }: Omit<ComponentProps<'input'>, 'type'> & { label: string; hint?: string }) {
  return (
    <label className={cx('flex min-h-8 cursor-pointer items-start gap-2.5 pointer-coarse:min-h-11 pointer-coarse:items-center', className)}>
      <input type="checkbox" className="mt-0.5 size-[18px] shrink-0 accent-action pointer-coarse:mt-0" {...rest} />
      <span>
        {label}
        {hint && <span className="block text-small text-ink-muted">{hint}</span>}
      </span>
    </label>
  )
}
