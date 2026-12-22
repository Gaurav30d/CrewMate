import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { Select, TextArea } from '../../components/ui/Field'
import { GenerationStatus } from '../../components/ui/GenerationStatus'
import { EmptyState } from '../../components/ui/states'
import { toast, toastError } from '../../components/ui/toast'
import { useGeneration } from '../../lib/generation'
import { useRecentIdeas } from '../ideas/api'
import { LIBRARY_LIMITS, useLibraryMutations } from '../library/api'
import { generateHooks, STUDIO_LIMITS, type HooksResult } from './api'
import { clip, ideaToPrompt } from './compose'
import { ContextFields, CopyButton, ResultHeader, SavedLink, ToolLayout, type ToolProps } from './parts'
import { optionalContext, prepareTool, useToolInput, type HooksInput, type ScriptInput } from './studioState'

/** Fills the idea box from the vault, leaving the text free to edit. */
export function VaultPicker({ onPick }: { onPick: (text: string) => void }) {
  const ideas = useRecentIdeas(100).data?.content ?? []
  if (!ideas.length) return null
  return (
    <Select
      label="Start from your vault"
      optional
      value=""
      onValue={(id) => {
        const idea = ideas.find((i) => i.id === id)
        if (idea) onPick(ideaToPrompt(idea))
      }}
      options={[{ value: '', label: 'Choose an idea…' }, ...ideas.map((i) => ({ value: i.id, label: i.title }))]}
    />
  )
}

export function HooksTool({ context, setContext }: ToolProps) {
  const navigate = useNavigate()
  const generation = useGeneration<HooksResult>('hooks')
  const [input, update] = useToolInput<HooksInput>('hooks', { idea: '', count: '5' })
  const [tried, setTried] = useState(false)
  const { create } = useLibraryMutations()
  const { stored } = generation

  const submit = () => {
    setTried(true)
    const idea = input.idea.trim()
    if (!idea || !context.niche.trim()) return
    generation.run(idea, (signal) => generateHooks({ idea, niche: context.niche.trim(), ...optionalContext(context), hookCount: Number(input.count) }, signal))
  }

  return (
    <ToolLayout
      onSubmit={submit}
      action={stored ? 'Find more hooks' : 'Find hooks'}
      busy={generation.running}
      hasResults={!!stored}
      form={
        <>
          <VaultPicker onPick={(idea) => update({ idea })} />
          <TextArea label="The idea" className="max-h-64" rows={5} maxLength={STUDIO_LIMITS.idea} limit={STUDIO_LIMITS.idea} value={input.idea} onValue={(idea) => update({ idea })} error={tried && !input.idea.trim() ? 'Describe the idea first.' : null} />
          <Select label="How many" value={input.count} onValue={(count) => update({ count })} options={['3', '5', '8', '10'].map((n) => ({ value: n, label: n }))} />
          <ContextFields context={context} setContext={setContext} nicheRequired showErrors={tried} />
        </>
      }
    >
      <GenerationStatus {...generation} doing="Trying different ways in" />
      {stored ? (
        <>
          <ResultHeader title="Hooks" label={`For: ${stored.label}`} onClear={generation.clear} />
          <ul>
            {stored.result.hooks.map((item, index) => (
              <li key={index} className="border-b border-line py-4">
                <p className="text-read font-medium">“{item.hook}”</p>
                <p className="text-small text-ink-muted">{item.angle}</p>
                <div className="mt-2 -ml-2.5 flex flex-wrap items-center gap-1">
                  <Button
                    size="sm"
                    variant="quiet"
                    onClick={() => {
                      prepareTool<ScriptInput>('script', { idea: stored.label, hook: clip(item.hook, STUDIO_LIMITS.hook) })
                      navigate('/app/studio/script')
                    }}
                  >
                    Write the script
                  </Button>
                  {stored.saved[index] ? (
                    <span className="px-2.5">
                      <SavedLink to={`/app/library/${stored.saved[index]}`}>In your library</SavedLink>
                    </span>
                  ) : (
                    <Button
                      size="sm"
                      variant="quiet"
                      busy={create.isPending && create.variables?.content === item.hook}
                      onClick={async () => {
                        try {
                          const saved = await create.mutateAsync({ title: clip(stored.label.split('\n')[0], LIBRARY_LIMITS.title), contentType: 'HOOK', content: item.hook })
                          generation.markSaved({ [index]: saved.id })
                          toast('Hook saved to your library')
                        } catch (error) {
                          toastError(error)
                        }
                      }}
                    >
                      Save
                    </Button>
                  )}
                  <CopyButton text={item.hook} />
                </div>
              </li>
            ))}
          </ul>
        </>
      ) : (
        !generation.running && (
          <EmptyState title="Find the first line" note="say it out loud">
            Each hook takes a different angle on the same idea. Keep the one you’d actually say.
          </EmptyState>
        )
      )}
    </ToolLayout>
  )
}
