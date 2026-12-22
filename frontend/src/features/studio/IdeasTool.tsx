import { useNavigate } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { Button } from '../../components/ui/Button'
import { Checkbox, Select, TextArea, TextField } from '../../components/ui/Field'
import { GenerationStatus } from '../../components/ui/GenerationStatus'
import { EmptyState } from '../../components/ui/states'
import { toast, toastError } from '../../components/ui/toast'
import { useGeneration } from '../../lib/generation'
import { useAccounts } from '../analytics/api'
import { confidenceLabel } from '../brand-brain/api'
import { useIdeaMutations } from '../ideas/api'
import { generateIdeas, STUDIO_LIMITS, type GeneratedIdea, type IdeasResult } from './api'
import { generatedToIdea } from './compose'
import { ResultHeader, SavedLink, ToolLayout, type ToolProps } from './parts'
import { useToolInput } from './studioState'

export function IdeasTool({ context }: ToolProps) {
  const navigate = useNavigate()
  const client = useQueryClient()
  const generation = useGeneration<IdeasResult>('ideas')
  const [input, update] = useToolInput('ideas', { count: '5', instructions: '', format: '', useChannel: false })
  const account = useAccounts().data?.find((a) => a.connectionStatus === 'ACTIVE')
  const { create } = useIdeaMutations()
  const { stored } = generation

  const submit = () =>
    generation.run(input.instructions.trim() || 'From your profile, Brand Brain and recent ideas', (signal) =>
      generateIdeas(
        {
          ideaCount: Number(input.count),
          language: context.language.trim() || undefined,
          instructions: input.instructions.trim() || undefined,
          preferredFormat: input.format.trim() || undefined,
          accountId: input.useChannel && account ? account.accountId : undefined,
        },
        signal,
      ),
    )

  const save = async (idea: GeneratedIdea, index: number) => {
    const existing = stored?.saved[index]
    if (existing) return existing
    try {
      const saved = await create.mutateAsync(generatedToIdea(idea))
      generation.markSaved({ [index]: saved.id })
      client.setQueryData(['ideas', 'one', saved.id], saved)
      return saved.id
    } catch (error) {
      toastError(error)
      return null
    }
  }

  const summary = stored?.result.contextSummary
  return (
    <ToolLayout
      onSubmit={submit}
      action={stored ? 'Suggest again' : 'Suggest ideas'}
      busy={generation.running}
      hasResults={!!stored}
      form={
        <>
          <TextArea label="What’s on your mind?" optional rows={4} maxLength={STUDIO_LIMITS.instructions} limit={STUDIO_LIMITS.instructions} placeholder="For example, something for people who just started" hint="Leave it empty to use your profile and Brand Brain." value={input.instructions} onValue={(instructions) => update({ instructions })} />
          <TextField label="Format" optional maxLength={STUDIO_LIMITS.format} placeholder="For example, short tutorial" value={input.format} onValue={(format) => update({ format })} />
          <Select label="How many" value={input.count} onValue={(count) => update({ count })} options={['3', '5', '8', '10'].map((n) => ({ value: n, label: n }))} />
          {account && <Checkbox label="Look at my recent videos" hint={account.externalAccountName} checked={input.useChannel} onChange={(e) => update({ useChannel: e.target.checked })} />}
        </>
      }
    >
      <GenerationStatus {...generation} doing="Looking for ideas that fit you" />
      {stored ? (
        <>
          <ResultHeader title="Suggested ideas" label={stored.label} onClear={generation.clear} />
          <ul className="grid gap-4">
            {stored.result.ideas.map((idea, index) => {
              const saved = stored.saved[index]
              return (
                <li key={index} className="slip bg-mustard-soft p-5">
                  <h3 className="pr-6 text-section">{idea.title}</h3>
                  <p className="mt-1.5">{idea.coreConcept}</p>
                  <p className="mt-3 border-l-2 border-dotted border-mustard-ink pl-3">“{idea.openingHookAngle}”</p>
                  <details className="mt-3">
                    <summary className="w-fit rounded-sm font-medium">Outline and reasoning</summary>
                    <p className="mt-2 whitespace-pre-line">{idea.description}</p>
                    <p className="mt-2">
                      <strong className="font-semibold">Why it fits:</strong> {idea.fitRationale}
                    </p>
                    <p className="mt-2 text-small text-mustard-ink">
                      {[idea.suggestedFormat, idea.contentCategory, confidenceLabel[idea.confidence]].filter(Boolean).join(' · ')}
                    </p>
                  </details>
                  <div className="mt-4 flex flex-wrap items-center gap-2">
                    {saved ? (
                      <SavedLink to={`/app/ideas/${saved}`}>In your vault</SavedLink>
                    ) : (
                      <Button size="sm" busy={create.isPending && create.variables?.title === generatedToIdea(idea).title} onClick={async () => (await save(idea, index)) && toast('Added to your Idea Vault')}>
                        Keep this idea
                      </Button>
                    )}
                    <Button
                      size="sm"
                      variant="quiet"
                      onClick={async () => {
                        const id = await save(idea, index)
                        if (id) navigate(`/app/studio/hooks?idea=${id}`)
                      }}
                    >
                      {saved ? 'Find a hook' : 'Keep and find a hook'}
                    </Button>
                  </div>
                </li>
              )
            })}
          </ul>
          <div className="mt-5 text-small text-ink-muted">
            {summary && (
              <p>
                Based on {[summary.hasCreatorProfile && 'your profile', summary.activeBrandBrainAttributesCount && `${summary.activeBrandBrainAttributesCount} Brand Brain traits`, summary.recentVideosCount && `${summary.recentVideosCount} recent videos`, summary.existingIdeasCount && `${summary.existingIdeasCount} existing ideas`].filter(Boolean).join(', ') || 'what you typed'}
                .
              </p>
            )}
            {stored.result.limitations.map((limit) => (
              <p key={limit}>{limit}</p>
            ))}
          </div>
        </>
      ) : (
        !generation.running && (
          <EmptyState title="Stuck? Start with a nudge." note="you choose, always">
            Suggestions stay here until you keep or clear them. Only the ones you keep go to your vault.
          </EmptyState>
        )
      )}
    </ToolLayout>
  )
}
