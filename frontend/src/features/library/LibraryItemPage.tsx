import { useMemo, useState, type FormEvent } from 'react'
import { Navigate, useNavigate, useParams } from 'react-router-dom'
import { Page } from '../../components/layout/Page'
import { Button } from '../../components/ui/Button'
import { DraftNotice } from '../../components/ui/DraftNotice'
import { Select, TextArea, TextField } from '../../components/ui/Field'
import { ErrorState, FormError, Skeleton } from '../../components/ui/states'
import { toast } from '../../components/ui/toast'
import { formatDate } from '../../lib/dates'
import { useDraft } from '../../lib/drafts'
import { contentTypeLabel, itemPath, LIBRARY_LIMITS, useLibraryItem, useLibraryMutations, type LibraryItem } from './api'
import { BackToLibrary, ItemActions } from './ItemActions'

function Editor({ item }: { item?: LibraryItem }) {
  const navigate = useNavigate()
  const saved = useMemo(() => ({ title: item?.title ?? '', content: item?.content ?? '', contentType: (item?.contentType ?? 'SCRIPT') as 'HOOK' | 'SCRIPT' }), [item])
  const draft = useDraft(`library.${item?.id ?? 'new'}`, saved)
  const { title, content, contentType } = draft.value
  const [touched, setTouched] = useState(false)
  const { create, update } = useLibraryMutations()
  const mutation = item ? update : create

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setTouched(true)
    if (!title.trim() || !content.trim()) return
    try {
      if (item) {
        await update.mutateAsync({ id: item.id, body: { title: title.trim(), content: content.trim() } })
        draft.reset({ title: title.trim(), content: content.trim(), contentType })
        toast('Saved')
      } else {
        const created = await create.mutateAsync({ title: title.trim(), content: content.trim(), contentType })
        draft.reset()
        toast('Saved to your library')
        navigate(itemPath(created), { replace: true })
      }
    } catch {
      // Shown in the form.
    }
  }
  const words = content.trim() ? content.trim().split(/\s+/).length : 0

  return (
    <>
      <form onSubmit={submit} className="grid gap-5">
        <DraftNotice show={draft.restored} onDiscard={() => draft.reset()} />
        <FormError error={mutation.error} />
        {!item && <Select label="Type" value={contentType} onValue={(value) => draft.update({ contentType: value })} options={[{ value: 'SCRIPT', label: 'Script' }, { value: 'HOOK', label: 'Hook' }]} />}
        <TextField label="Title" maxLength={LIBRARY_LIMITS.title} limit={LIBRARY_LIMITS.title} value={title} onValue={(value) => draft.update({ title: value })} error={touched && !title.trim() ? 'Give it a title.' : null} />
        <TextArea label={contentTypeLabel[contentType]} rows={contentType === 'HOOK' ? 4 : 16} maxLength={LIBRARY_LIMITS.content} limit={LIBRARY_LIMITS.content} className="leading-[1.7]" value={content} onValue={(value) => draft.update({ content: value })} error={touched && !content.trim() ? 'Write something first.' : null} />
        <div className="flex flex-wrap items-center gap-3">
          <Button type="submit" variant="primary" busy={mutation.isPending} disabled={!!item && !draft.dirty}>
            {item ? 'Save changes' : 'Save to library'}
          </Button>
          <p className="text-small text-ink-muted">
            {words} {words === 1 ? 'word' : 'words'}
            {contentType === 'SCRIPT' && words > 0 && `, about ${Math.max(1, Math.round(words / 150))} min read aloud`}
            {draft.dirty && '. Draft kept in this browser'}
          </p>
        </div>
      </form>
      {item && <ItemActions id={item.id} title={item.title} text={content} canRepurpose onDeleted={() => draft.reset()} />}
    </>
  )
}

export default function LibraryItemPage() {
  const { id } = useParams()
  const isNew = id === 'new'
  const { data, error, refetch } = useLibraryItem(isNew ? null : id)
  if (data?.contentType === 'REPURPOSED') return <Navigate to={itemPath(data)} replace />
  return (
    <Page title={isNew ? 'Write something' : data ? contentTypeLabel[data.contentType] : 'Library item'} width="read" intro={data && `Added ${formatDate(data.createdAt)}`}>
      <BackToLibrary />
      {isNew ? <Editor /> : data ? <Editor item={data} /> : error ? <ErrorState error={error} what="this item" onRetry={() => void refetch()} /> : <Skeleton />}
    </Page>
  )
}
