import { ArrowLeft, CalendarPlus, Copy, Shapes, Trash2 } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { ConfirmButton } from '../../components/ui/Dialog'
import { toast, toastError } from '../../components/ui/toast'
import { useLibraryMutations } from './api'

export const BackToLibrary = () => (
  <Link to="/app/library" className="mb-4 inline-flex min-h-8 items-center gap-1.5 text-ink-muted hover:text-ink">
    <ArrowLeft className="size-4" /> Content Library
  </Link>
)

export function ItemActions({ id, title, text, canRepurpose, onDeleted }: { id: string; title: string; text: string; canRepurpose: boolean; onDeleted: () => void }) {
  const navigate = useNavigate()
  const { remove } = useLibraryMutations()
  return (
    <div className="mt-8 flex flex-wrap gap-2 border-t border-line pt-5">
      <Button asChild>
        <Link to={`/app/calendar?new=1&item=${id}`}>
          <CalendarPlus /> Schedule
        </Link>
      </Button>
      {canRepurpose && (
        <Button asChild>
          <Link to={`/app/studio/repurpose?item=${id}`}>
            <Shapes /> Repurpose
          </Link>
        </Button>
      )}
      <Button
        variant="quiet"
        onClick={() => {
          navigator.clipboard.writeText(text).then(
            () => toast('Copied'),
            () => toast('Your browser blocked copying. Select the text instead.'),
          )
        }}
      >
        <Copy /> Copy text
      </Button>
      <ConfirmButton
        trigger={(open) => (
          <Button variant="quiet" className="text-danger" onClick={open}>
            <Trash2 /> Delete
          </Button>
        )}
        title="Delete this from your library?"
        description={`“${title}” will be gone for good.`}
        confirmLabel="Delete"
        onConfirm={async () => {
          try {
            await remove.mutateAsync(id)
          } catch (error) {
            toastError(error)
            throw error
          }
          onDeleted()
          toast('Deleted from your library')
          navigate('/app/library')
        }}
      />
    </div>
  )
}
