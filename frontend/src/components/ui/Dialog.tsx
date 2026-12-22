import { Dialog as Radix } from 'radix-ui'
import { X } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Button, IconButton } from './Button'

interface Props {
  open: boolean
  onClose?: () => void
  title: string
  description?: ReactNode
  children?: ReactNode
}

/** For short, blocking decisions. Without `onClose` it can only be answered, not dismissed. */
export function Dialog({ open, onClose, title, description, children }: Props) {
  return (
    <Radix.Root open={open} onOpenChange={(next) => !next && onClose?.()}>
      <Radix.Portal>
        <Radix.Overlay className="fixed inset-0 z-50 animate-fade bg-ink/45" />
        <Radix.Content
          aria-describedby={description ? undefined : ''}
          onEscapeKeyDown={(e) => !onClose && e.preventDefault()}
          onPointerDownOutside={(e) => !onClose && e.preventDefault()}
          className="fixed inset-0 z-50 m-auto h-fit max-h-[calc(100dvh-2rem)] w-[calc(100vw-2rem)] max-w-md animate-rise overflow-y-auto rounded-lg bg-surface p-6 shadow-float outline-none"
        >
          <div className="flex items-start justify-between gap-4">
            <Radix.Title className="text-title">{title}</Radix.Title>
            {onClose && (
              <Radix.Close asChild>
                <IconButton label="Close">
                  <X />
                </IconButton>
              </Radix.Close>
            )}
          </div>
          {description && <Radix.Description className="mt-2 text-ink-muted">{description}</Radix.Description>}
          <div className="mt-5">{children}</div>
        </Radix.Content>
      </Radix.Portal>
    </Radix.Root>
  )
}

interface ConfirmProps {
  trigger: (open: () => void) => ReactNode
  title: string
  description: string
  confirmLabel: string
  onConfirm: () => Promise<unknown>
}

/** Used before every permanent delete: the backend has no undo for those. */
export function ConfirmButton({ trigger, title, description, confirmLabel, onConfirm }: ConfirmProps) {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const confirm = async () => {
    setBusy(true)
    try {
      await onConfirm()
      setOpen(false)
    } catch {
      // The caller reports the failure; the dialog stays so the person can retry.
    } finally {
      setBusy(false)
    }
  }
  return (
    <>
      {trigger(() => setOpen(true))}
      <Dialog open={open} onClose={() => setOpen(false)} title={title} description={description}>
        <div className="flex justify-end gap-2">
          <Button onClick={() => setOpen(false)}>Keep it</Button>
          <Button variant="danger" busy={busy} onClick={confirm}>
            {confirmLabel}
          </Button>
        </div>
      </Dialog>
    </>
  )
}
