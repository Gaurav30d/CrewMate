import { Button } from './Button'

/** Shown when a form opens with work that was never saved. */
export function DraftNotice({ show, onDiscard }: { show: boolean; onDiscard: () => void }) {
  if (!show) return null
  return (
    <div className="flex items-center justify-between gap-3 rounded-md bg-mustard-soft py-1.5 pr-1.5 pl-3">
      <p>Your unsaved draft is back.</p>
      <Button size="sm" variant="quiet" onClick={onDiscard}>
        Discard
      </Button>
    </div>
  )
}
