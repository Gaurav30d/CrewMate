import { cx } from '../../lib/cx'

/** A row of filters or view switches. Buttons rather than tabs: the content below is one list. */
export function FilterTabs<T extends string>({ label, value, onValue, options }: { label: string; value: T; onValue: (value: T) => void; options: { value: T; label: string }[] }) {
  return (
    <div role="group" aria-label={label} className="flex max-w-full gap-1 overflow-x-auto p-0.5">
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          aria-pressed={value === option.value}
          onClick={() => onValue(option.value)}
          className={cx(
            'h-8 shrink-0 rounded-md px-3 transition-colors pointer-coarse:h-11',
            value === option.value ? 'bg-ink font-medium text-white' : 'text-ink-muted hover:bg-sunk hover:text-ink',
          )}
        >
          {option.label}
        </button>
      ))}
    </div>
  )
}
