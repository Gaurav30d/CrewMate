import { Dialog as Radix } from 'radix-ui'
import { X } from 'lucide-react'
import type { ReactNode } from 'react'
import { useMediaQuery } from '../../lib/useMediaQuery'
import { IconButton } from './Button'

/**
 * Shows one item without losing the list. Sits beside the page on wide screens,
 * slides over it on smaller ones and fills a phone.
 */
export function SidePanel({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const beside = useMediaQuery('(min-width: 1440px)')
  if (beside) {
    return (
      <aside aria-label={title} className="sticky top-0 h-dvh w-[440px] shrink-0 animate-slide overflow-y-auto border-l border-line bg-white p-6">
        <div className="mb-5 flex items-start justify-between gap-4">
          <h2 className="text-section">{title}</h2>
          <IconButton label="Close panel" onClick={onClose}>
            <X />
          </IconButton>
        </div>
        {children}
      </aside>
    )
  }
  return (
    <Radix.Root open onOpenChange={(open) => !open && onClose()}>
      <Radix.Portal>
        <Radix.Overlay className="fixed inset-0 z-40 animate-fade bg-ink/25" />
        <Radix.Content
          aria-describedby=""
          className="fixed inset-y-0 right-0 z-40 w-full animate-slide overflow-y-auto bg-white p-5 shadow-float outline-none sm:w-[460px] sm:p-6"
        >
          <div className="mb-5 flex items-start justify-between gap-4">
            <Radix.Title className="text-section">{title}</Radix.Title>
            <Radix.Close asChild>
              <IconButton label="Close panel">
                <X />
              </IconButton>
            </Radix.Close>
          </div>
          {children}
        </Radix.Content>
      </Radix.Portal>
    </Radix.Root>
  )
}
