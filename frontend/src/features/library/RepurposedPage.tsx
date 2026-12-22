import { Plus, X } from 'lucide-react'
import { useMemo, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import { Page } from '../../components/layout/Page'
import { Button, IconButton } from '../../components/ui/Button'
import { DraftNotice } from '../../components/ui/DraftNotice'
import { TextArea, TextField } from '../../components/ui/Field'
import { ErrorState, FormError, Skeleton } from '../../components/ui/states'
import { toast } from '../../components/ui/toast'
import { formatDate } from '../../lib/dates'
import { useDraft } from '../../lib/drafts'
import { isVideoPlatform, platformLabel, useLibraryItem, useLibraryMutations, useRepurposedItem, type RepurposedItem, type ScriptSection } from './api'
import { BackToLibrary, ItemActions } from './ItemActions'
import { repurposedToText } from './text'

function Editor({ item }: { item: RepurposedItem }) {
  const video = isVideoPlatform(item.platform)
  const saved = useMemo(
    () => ({
      title: item.title,
      hook: item.hook,
      sections: item.sections ?? [],
      body: item.body ?? '',
      caption: item.caption ?? '',
      callToAction: item.callToAction,
      hashtags: (item.hashtags ?? []).join(' '),
      seconds: item.estimatedDurationSeconds ? String(item.estimatedDurationSeconds) : '',
    }),
    [item],
  )
  const draft = useDraft(`repurposed.${item.id}`, saved)
  const { value, update } = draft
  const [touched, setTouched] = useState(false)
  const { updateRepurposed } = useLibraryMutations()
  const source = useLibraryItem(item.sourceLibraryItemId)

  const setSection = (index: number, patch: Partial<ScriptSection>) => update({ sections: value.sections.map((s, i) => (i === index ? { ...s, ...patch } : s)) })
  const seconds = Number(value.seconds)
  const need = (ok: unknown, message: string) => (touched && !ok ? message : null)
  const valid =
    value.title.trim() && value.hook.trim() && value.callToAction.trim() &&
    (video ? value.sections.length > 0 && value.sections.every((s) => s.label.trim() && s.spokenText.trim()) && Number.isInteger(seconds) && seconds >= 1 && seconds <= 3600 : value.body.trim())

  const fields = {
    title: value.title.trim(),
    hook: value.hook.trim(),
    sections: value.sections,
    body: value.body.trim() || null,
    caption: value.caption.trim() || null,
    callToAction: value.callToAction.trim(),
    hashtags: value.hashtags.split(/[\s,]+/).filter(Boolean).slice(0, 30),
    estimatedDurationSeconds: value.seconds ? seconds : null,
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setTouched(true)
    if (!valid) return
    try {
      await updateRepurposed.mutateAsync({ id: item.id, body: fields })
      draft.reset(value)
      toast('Saved')
    } catch {
      // Shown in the form.
    }
  }

  return (
    <>
      {source.data && (
        <p className="mb-5 text-ink-muted">
          Made from{' '}
          <Link to={`/app/library/${source.data.id}`} className="text-link underline underline-offset-4">
            {source.data.title}
          </Link>
        </p>
      )}
      <form onSubmit={submit} className="grid gap-5">
        <DraftNotice show={draft.restored} onDiscard={() => draft.reset()} />
        <FormError error={updateRepurposed.error} />
        <TextField label="Title" maxLength={200} value={value.title} onValue={(title) => update({ title })} error={need(value.title.trim(), 'Give it a title.')} />
        <TextArea label="Hook" rows={2} maxLength={1000} limit={1000} value={value.hook} onValue={(hook) => update({ hook })} error={need(value.hook.trim(), 'Add the opening line.')} />
        {video ? (
          <fieldset className="grid gap-4">
            <legend className="mb-2 text-section font-semibold">Sections</legend>
            {value.sections.map((section, index) => (
              <div key={index} className="grid gap-3 border-l-2 border-dotted border-line-strong pl-4">
                <div className="flex items-end gap-2">
                  <div className="flex-1">
                    <TextField label={`Section ${index + 1}`} maxLength={100} value={section.label} onValue={(label) => setSection(index, { label })} error={need(section.label.trim(), 'Name this section.')} />
                  </div>
                  <IconButton label={`Remove section ${index + 1}`} className="mb-1.5" disabled={value.sections.length === 1} onClick={() => update({ sections: value.sections.filter((_, i) => i !== index) })}>
                    <X />
                  </IconButton>
                </div>
                <TextArea label="What you say" maxLength={2000} limit={2000} value={section.spokenText} onValue={(spokenText) => setSection(index, { spokenText })} error={need(section.spokenText.trim(), 'Write what you say here.')} />
                <TextField label="On screen" optional maxLength={500} value={section.visualSuggestion ?? ''} onValue={(visualSuggestion) => setSection(index, { visualSuggestion })} />
              </div>
            ))}
            <Button size="sm" className="justify-self-start" disabled={value.sections.length >= 20} onClick={() => update({ sections: [...value.sections, { label: '', spokenText: '', visualSuggestion: null }] })}>
              <Plus /> Add section
            </Button>
          </fieldset>
        ) : (
          <TextArea label="Text" rows={10} maxLength={8000} limit={8000} value={value.body} onValue={(body) => update({ body })} error={need(value.body.trim(), 'Write the post first.')} />
        )}
        <TextArea label="Caption" optional maxLength={2200} limit={2200} value={value.caption} onValue={(caption) => update({ caption })} />
        <TextField label="Call to action" maxLength={1000} value={value.callToAction} onValue={(callToAction) => update({ callToAction })} error={need(value.callToAction.trim(), 'Say what people should do next.')} />
        <TextField label="Hashtags" optional hint="Separate with spaces, up to 30" value={value.hashtags} onValue={(hashtags) => update({ hashtags })} />
        {video && <TextField label="Length in seconds" type="number" min={1} max={3600} value={value.seconds} onValue={(s) => update({ seconds: s })} error={need(Number.isInteger(seconds) && seconds >= 1 && seconds <= 3600, 'Enter 1 to 3600 seconds.')} />}
        <Button type="submit" variant="primary" className="justify-self-start" busy={updateRepurposed.isPending} disabled={!draft.dirty}>
          Save changes
        </Button>
      </form>
      <ItemActions id={item.id} title={item.title} text={repurposedToText(fields)} canRepurpose={false} onDeleted={() => draft.reset()} />
    </>
  )
}

export default function RepurposedPage() {
  const { data, error, refetch } = useRepurposedItem(useParams().id!)
  return (
    <Page title={data ? platformLabel(data.platform) : 'Repurposed draft'} width="read" intro={data && `Added ${formatDate(data.createdAt)}`}>
      <BackToLibrary />
      {data ? <Editor item={data} /> : error ? <ErrorState error={error} what="this draft" onRetry={() => void refetch()} /> : <Skeleton />}
    </Page>
  )
}
