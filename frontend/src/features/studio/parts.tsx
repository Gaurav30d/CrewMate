import { Check, Copy } from 'lucide-react'
import { useState, type FormEvent, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { TextArea, TextField } from '../../components/ui/Field'
import { toast } from '../../components/ui/toast'
import { STUDIO_LIMITS, type CreatorContext } from './api'

export interface ToolProps {
  context: CreatorContext
  setContext: (patch: Partial<CreatorContext>) => void
}

export function ToolLayout({ onSubmit, form, action, busy, hasResults, children }: { onSubmit: () => void; form: ReactNode; action: string; busy: boolean; hasResults: boolean; children: ReactNode }) {
  return (
    <div className="grid grid-cols-[minmax(0,1fr)] items-start gap-x-14 gap-y-10 xl:grid-cols-[minmax(0,380px)_minmax(0,1fr)]">
      <form
        noValidate
        className="grid gap-4"
        onSubmit={(event: FormEvent) => {
          event.preventDefault()
          onSubmit()
        }}
      >
        {form}
        <Button type="submit" variant={hasResults ? 'secondary' : 'primary'} busy={busy} className="justify-self-start">
          {action}
        </Button>
      </form>
      <div className="min-w-0">{children}</div>
    </div>
  )
}

export function ContextFields({ context, setContext, nicheRequired, showErrors }: ToolProps & { nicheRequired: boolean; showErrors: boolean }) {
  const missing = nicheRequired && !context.niche.trim()
  const [open, setOpen] = useState(missing)
  return (
    <details open={open || (showErrors && missing)} onToggle={(e) => setOpen(e.currentTarget.open)} className="border-y border-line py-3">
      <summary className="rounded-sm">
        <span className="font-medium">Who it’s for</span>
        <span className="text-ink-muted"> · {[context.niche, context.language].filter(Boolean).join(', ') || 'not filled in'}</span>
      </summary>
      <div className="mt-4 grid gap-4">
        <TextField label="Your niche" optional={!nicheRequired} maxLength={STUDIO_LIMITS.niche} value={context.niche} onValue={(niche) => setContext({ niche })} error={showErrors && missing ? 'Add your niche, for example “home cooking”.' : null} />
        <TextField label="Audience" optional maxLength={STUDIO_LIMITS.targetAudience} value={context.targetAudience} onValue={(targetAudience) => setContext({ targetAudience })} />
        <TextArea label="How you sound" optional rows={2} maxLength={STUDIO_LIMITS.brandVoice} limit={STUDIO_LIMITS.brandVoice} value={context.brandVoice} onValue={(brandVoice) => setContext({ brandVoice })} />
        <TextField label="Language" optional maxLength={STUDIO_LIMITS.language} value={context.language} onValue={(language) => setContext({ language })} />
        <p className="text-small text-ink-muted">
          Changes here apply to the studio only.{' '}
          <Link to="/app/profile" className="text-link underline">
            Edit your profile
          </Link>
        </p>
      </div>
    </details>
  )
}

export function ResultHeader({ title, label, onClear }: { title: string; label: string; onClear: () => void }) {
  return (
    <div className="mb-3 flex items-start justify-between gap-4 border-b border-line pb-2">
      <div className="min-w-0">
        <h2 className="text-section">{title}</h2>
        <p className="line-clamp-1 text-small text-ink-muted">{label}</p>
      </div>
      <Button size="sm" variant="quiet" onClick={onClear}>
        Clear
      </Button>
    </div>
  )
}

export function CopyButton({ text }: { text: string }) {
  return (
    <Button
      size="sm"
      variant="quiet"
      onClick={() => {
        navigator.clipboard.writeText(text).then(
          () => toast('Copied'),
          () => toast('Your browser blocked copying. Select the text instead.'),
        )
      }}
    >
      <Copy /> Copy
    </Button>
  )
}

export function SavedLink({ to, children = 'Saved' }: { to: string; children?: ReactNode }) {
  return (
    <Link to={to} className="inline-flex min-h-8 items-center gap-1.5 text-small font-medium text-sage-ink underline-offset-4 hover:underline">
      <Check className="size-4" /> {children}
    </Link>
  )
}
