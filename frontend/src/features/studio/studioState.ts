import { useState } from 'react'
import { readDraft, writeDraft } from '../../lib/drafts'
import type { CreatorContext } from './api'

export interface HooksInput {
  idea: string
  count: string
}
export interface ScriptInput {
  idea: string
  hook: string
  platform: string
  seconds: string
}
export interface RepurposeInput {
  libraryItemId: string
  sourceType: 'HOOK' | 'SCRIPT' | 'IDEA' | 'OTHER'
  sourceTitle: string
  sourceContent: string
  targets: string[]
  instructions: string
}

/** Tool inputs stay filled in between visits, and one tool can prepare the next. */
export const inputKey = (tool: string) => `studio.${tool}`
export const prepareTool = <T extends object>(tool: string, patch: Partial<T>) => writeDraft(inputKey(tool), { ...readDraft<T>(inputKey(tool)), ...patch })

export function useToolInput<T extends object>(tool: string, initial: T) {
  const [value, setValue] = useState<T>(() => ({ ...initial, ...readDraft<T>(inputKey(tool)) }))
  const update = (patch: Partial<T>) => {
    const next = { ...value, ...patch }
    setValue(next)
    writeDraft(inputKey(tool), next)
  }
  return [value, update] as const
}

export const optionalContext = (context: CreatorContext) => ({
  targetAudience: context.targetAudience.trim() || undefined,
  brandVoice: context.brandVoice.trim() || undefined,
  language: context.language.trim() || undefined,
})
