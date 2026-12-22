import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { Checkbox, Select, TextArea, TextField } from '../../components/ui/Field'
import { GenerationStatus } from '../../components/ui/GenerationStatus'
import { EmptyState } from '../../components/ui/states'
import { toast, toastError } from '../../components/ui/toast'
import { useGeneration } from '../../lib/generation'
import { contentTypeLabel, platformLabel, platforms, useLibraryItem, useLibraryMutations, useLibraryOptions, type Platform } from '../library/api'
import { RepurposedView } from '../library/RepurposedView'
import { repurposedToText } from '../library/text'
import { repurpose, STUDIO_LIMITS, type RepurposeResult } from './api'
import { ContextFields, CopyButton, ResultHeader, SavedLink, ToolLayout, type ToolProps } from './parts'
import { optionalContext, useToolInput, type RepurposeInput } from './studioState'

const initial: RepurposeInput = { libraryItemId: '', sourceType: 'SCRIPT', sourceTitle: '', sourceContent: '', targets: ['YOUTUBE_SHORT', 'LINKEDIN_POST'], instructions: '' }

export function RepurposeTool({ context, setContext }: ToolProps) {
  const generation = useGeneration<RepurposeResult>('repurpose')
  const [input, update] = useToolInput('repurpose', initial)
  const [tried, setTried] = useState(false)
  const recent = useLibraryOptions().data ?? []
  const linked = useLibraryItem(input.libraryItemId)
  // A deleted item can linger in a remembered form.
  const missing = linked.isError
  const items = (linked.data && !recent.some((i) => i.id === linked.data.id) ? [linked.data, ...recent] : recent).filter((i) => i.contentType !== 'REPURPOSED')
  const { saveDrafts } = useLibraryMutations()
  const { stored } = generation
  const fromLibrary = !!input.libraryItemId

  const submit = () => {
    setTried(true)
    if (!input.targets.length || missing || (!fromLibrary && !input.sourceContent.trim())) return
    const label = fromLibrary ? (linked.data?.title ?? 'Library item') : input.sourceTitle.trim() || input.sourceContent.trim().slice(0, 80)
    generation.run(label, (signal) =>
      repurpose(
        {
          // The backend accepts one source or the other, never both.
          ...(fromLibrary
            ? { libraryItemId: input.libraryItemId }
            : { sourceType: input.sourceType, sourceTitle: input.sourceTitle.trim() || undefined, sourceContent: input.sourceContent.trim() }),
          targetPlatforms: input.targets as Platform[],
          niche: context.niche.trim() || undefined,
          ...optionalContext(context),
          additionalInstructions: input.instructions.trim() || undefined,
        },
        signal,
      ),
    )
  }

  const save = async (indexes: number[]) => {
    if (!stored) return
    const { outputs, sourceLibraryItemId, sourceType } = stored.result
    try {
      const saved = await saveDrafts.mutateAsync(
        indexes.map((i) => {
          const { platform, title, hook, sections, body, caption, callToAction, hashtags, estimatedDurationSeconds } = outputs[i]
          return { platform, title, hook, sections: sections ?? [], body, caption, callToAction, hashtags: hashtags ?? [], estimatedDurationSeconds, sourceLibraryItemId, sourceType }
        }),
      )
      generation.markSaved(Object.fromEntries(indexes.map((index, i) => [index, saved[i].id])))
      toast(saved.length === 1 ? 'Draft saved to your library' : `${saved.length} drafts saved to your library`)
    } catch (error) {
      toastError(error)
    }
  }
  const unsaved = stored?.result.outputs.flatMap((_, i) => (stored.saved[i] ? [] : [i])) ?? []

  return (
    <ToolLayout
      onSubmit={submit}
      action={stored ? 'Reshape again' : 'Reshape it'}
      busy={generation.running}
      hasResults={!!stored}
      form={
        <>
          <Select
            label="Source"
            value={input.libraryItemId}
            onValue={(libraryItemId) => update({ libraryItemId })}
            error={missing ? 'This item is no longer in your library. Choose another.' : null}
            options={[{ value: '', label: 'Paste text' }, ...(fromLibrary && !linked.data ? [{ value: input.libraryItemId, label: missing ? 'Deleted item' : 'Loading…' }] : []), ...items.filter((i) => linked.data || i.id !== input.libraryItemId).map((i) => ({ value: i.id, label: `${i.title} (${contentTypeLabel[i.contentType]})` }))]}
          />
          {!fromLibrary && (
            <>
              <div className="grid grid-cols-2 gap-4">
                <Select label="It’s a" value={input.sourceType} onValue={(sourceType) => update({ sourceType })} options={[{ value: 'SCRIPT', label: 'Script' }, { value: 'HOOK', label: 'Hook' }, { value: 'IDEA', label: 'Idea' }, { value: 'OTHER', label: 'Something else' }]} />
                <TextField label="Title" optional maxLength={STUDIO_LIMITS.sourceTitle} value={input.sourceTitle} onValue={(sourceTitle) => update({ sourceTitle })} />
              </div>
              <TextArea label="Text" rows={6} maxLength={STUDIO_LIMITS.sourceContent} limit={STUDIO_LIMITS.sourceContent} value={input.sourceContent} onValue={(sourceContent) => update({ sourceContent })} error={tried && !input.sourceContent.trim() ? 'Paste the text to reshape.' : null} />
            </>
          )}
          <fieldset>
            <legend className="mb-1.5 font-medium">Turn it into</legend>
            {platforms.map((p) => (
              <Checkbox key={p.value} label={p.label} checked={input.targets.includes(p.value)} onChange={(e) => update({ targets: e.target.checked ? [...input.targets, p.value] : input.targets.filter((t) => t !== p.value) })} />
            ))}
            {tried && !input.targets.length && <p className="text-small font-medium text-danger">Choose at least one.</p>}
          </fieldset>
          <TextArea label="Anything to keep in mind" optional rows={2} maxLength={STUDIO_LIMITS.instructions} limit={STUDIO_LIMITS.instructions} value={input.instructions} onValue={(instructions) => update({ instructions })} />
          <ContextFields context={context} setContext={setContext} nicheRequired={false} showErrors={false} />
        </>
      }
    >
      <GenerationStatus {...generation} doing="Reshaping it for each place" />
      {stored ? (
        <>
          <ResultHeader title="Drafts" label={`From: ${stored.label}`} onClear={generation.clear} />
          {unsaved.length > 1 && (
            <Button variant="primary" busy={saveDrafts.isPending} onClick={() => void save(unsaved)} className="mb-2">
              Save all {unsaved.length} to library
            </Button>
          )}
          {stored.result.outputs.map((output, index) => (
            <article key={index} className="border-b border-line py-6">
              <p className="text-small text-ink-muted">{platformLabel(output.platform)}</p>
              <RepurposedView item={output} />
              <div className="mt-4 flex flex-wrap items-center gap-2">
                {stored.saved[index] ? (
                  <SavedLink to={`/app/library/repurposed/${stored.saved[index]}`}>In your library</SavedLink>
                ) : (
                  <Button size="sm" disabled={saveDrafts.isPending} onClick={() => void save([index])}>
                    Save to library
                  </Button>
                )}
                <CopyButton text={repurposedToText(output)} />
              </div>
            </article>
          ))}
        </>
      ) : (
        !generation.running && (
          <EmptyState title="One script, several shapes" note="same story, new shape">
            Drafts are text for you to record or post. CrewMate never publishes anything itself.
          </EmptyState>
        )
      )}
    </ToolLayout>
  )
}
