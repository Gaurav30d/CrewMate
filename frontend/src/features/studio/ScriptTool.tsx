import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import { Select, TextArea, TextField } from '../../components/ui/Field'
import { GenerationStatus } from '../../components/ui/GenerationStatus'
import { EmptyState } from '../../components/ui/states'
import { toast, toastError } from '../../components/ui/toast'
import { openingLine } from '../../lib/opening'
import { useGeneration } from '../../lib/generation'
import { LIBRARY_LIMITS, useLibraryMutations } from '../library/api'
import { generateScript, STUDIO_LIMITS, type ScriptResult } from './api'
import { clip, fitsLibrary, formatSeconds, scriptToText } from './compose'
import { VaultPicker } from './HooksTool'
import { ContextFields, CopyButton, ResultHeader, SavedLink, ToolLayout, type ToolProps } from './parts'
import { optionalContext, useToolInput, type ScriptInput } from './studioState'

const lengths = [15, 30, 60, 90, 180, 300, 600]

export function ScriptTool({ context, setContext }: ToolProps) {
  const navigate = useNavigate()
  const generation = useGeneration<ScriptResult>('script')
  const [input, update] = useToolInput<ScriptInput>('script', { idea: '', hook: '', platform: '', seconds: '60' })
  const [tried, setTried] = useState(false)
  const { create } = useLibraryMutations()
  const { stored } = generation
  const script = stored?.result

  const submit = () => {
    setTried(true)
    const idea = input.idea.trim()
    const hook = input.hook.trim()
    if (!idea || !hook || !context.niche.trim()) return
    generation.run(idea, (signal) =>
      generateScript({ idea, hook, niche: context.niche.trim(), ...optionalContext(context), platform: input.platform.trim() || undefined, durationSeconds: Number(input.seconds) }, signal),
    )
  }

  const save = async () => {
    if (!script) return null
    if (stored.saved.script) return stored.saved.script
    const content = scriptToText(script)
    if (!fitsLibrary(content)) {
      toast('This script is over 10,000 characters, more than the library can hold. Copy it instead.')
      return null
    }
    try {
      const item = await create.mutateAsync({ title: clip(script.title, LIBRARY_LIMITS.title), contentType: 'SCRIPT', content })
      generation.markSaved({ script: item.id })
      return item.id
    } catch (error) {
      toastError(error)
      return null
    }
  }

  return (
    <ToolLayout
      onSubmit={submit}
      action={stored ? 'Write it again' : 'Write the script'}
      busy={generation.running}
      hasResults={!!stored}
      form={
        <>
          <VaultPicker onPick={(idea) => update({ idea })} />
          <TextArea label="The idea" className="max-h-64" rows={4} maxLength={STUDIO_LIMITS.idea} limit={STUDIO_LIMITS.idea} value={input.idea} onValue={(idea) => update({ idea })} error={tried && !input.idea.trim() ? 'Describe the idea first.' : null} />
          <TextArea label="The hook" rows={2} maxLength={STUDIO_LIMITS.hook} limit={STUDIO_LIMITS.hook} value={input.hook} onValue={(hook) => update({ hook })} error={tried && !input.hook.trim() ? 'Add the opening line.' : null} />
          <div className="grid grid-cols-2 gap-4">
            <Select label="Length" value={input.seconds} onValue={(seconds) => update({ seconds })} options={lengths.map((n) => ({ value: String(n), label: formatSeconds(n) }))} />
            <TextField label="Where" optional maxLength={STUDIO_LIMITS.platform} placeholder="e.g. YouTube" value={input.platform} onValue={(platform) => update({ platform })} />
          </div>
          <ContextFields context={context} setContext={setContext} nicheRequired showErrors={tried} />
        </>
      }
    >
      <GenerationStatus {...generation} doing="Writing a first draft" />
      {script ? (
        <>
          <ResultHeader title="Script draft" label={`For: ${stored.label}`} onClear={generation.clear} />
          <article className="max-w-[720px] text-read">
            <h3 className="text-title">{script.title}</h3>
            <p className="mt-1 text-ui text-ink-muted">About {formatSeconds(script.estimatedDurationSeconds)}</p>
            {openingLine(script.hook, script.sections) && <p className="mt-5 font-medium">{script.hook}</p>}
            {script.sections.map((section, i) => (
              <section key={i} className="mt-6">
                <h4 className="font-display text-section font-semibold">{section.label}</h4>
                <p className="mt-1 whitespace-pre-line">{section.spokenText}</p>
                {section.visualSuggestion && <p className="mt-2 border-l-2 border-dotted border-line-strong pl-3 text-ui text-ink-muted">On screen: {section.visualSuggestion}</p>}
              </section>
            ))}
            <section className="mt-6">
              <h4 className="font-display text-section font-semibold">Call to action</h4>
              <p className="mt-1">{script.callToAction}</p>
            </section>
          </article>
          <div className="mt-7 flex flex-wrap items-center gap-2">
            {stored.saved.script ? (
              <SavedLink to={`/app/library/${stored.saved.script}`}>In your library</SavedLink>
            ) : (
              <Button variant="primary" busy={create.isPending} onClick={async () => (await save()) && toast('Script saved to your library')}>
                Save to library
              </Button>
            )}
            <Button
              onClick={async () => {
                const id = await save()
                if (id) navigate(`/app/studio/repurpose?item=${id}`)
              }}
            >
              {stored.saved.script ? 'Repurpose it' : 'Save and repurpose'}
            </Button>
            <CopyButton text={scriptToText(script)} />
          </div>
          <p className="mt-3 text-small text-ink-muted">You can edit the script once it’s in your library.</p>
        </>
      ) : (
        !generation.running && (
          <EmptyState title="Turn the hook into a script" note="rough is good">
            You get an opening, clear sections and a close. Treat it as a first draft to make your own.
          </EmptyState>
        )
      )}
    </ToolLayout>
  )
}
