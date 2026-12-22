import { openingLine } from '../../lib/opening'
import type { Idea } from '../ideas/api'
import { IDEA_LIMITS } from '../ideas/api'
import { LIBRARY_LIMITS } from '../library/api'
import { STUDIO_LIMITS, type GeneratedIdea, type ScriptResult } from './api'

const clip = (text: string, max: number) => (text.length <= max ? text : `${text.slice(0, max - 1).trimEnd()}…`)

/** The vault stores a title, notes and a category, so the richer AI idea becomes readable notes. */
export const generatedToIdea = (idea: GeneratedIdea) => ({
  title: clip(idea.title, IDEA_LIMITS.title),
  description: clip(
    [idea.coreConcept, idea.description, `Opening: ${idea.openingHookAngle}`, `Format: ${idea.suggestedFormat}`].filter(Boolean).join('\n\n'),
    IDEA_LIMITS.description,
  ),
  category: clip(idea.contentCategory, IDEA_LIMITS.category) || null,
})

export const ideaToPrompt = (idea: Pick<Idea, 'title' | 'description'>) => clip([idea.title, idea.description].filter(Boolean).join('\n\n'), STUDIO_LIMITS.idea)

/** The library stores plain text, so the sections are written out in order. */
export const scriptToText = (script: ScriptResult) =>
  [
    openingLine(script.hook, script.sections),
    ...script.sections.map((s) => [`[${s.label}]`, s.spokenText, s.visualSuggestion && `(On screen: ${s.visualSuggestion})`].filter(Boolean).join('\n')),
    `[Call to action]\n${script.callToAction}`,
  ]
    .filter(Boolean)
    .join('\n\n')

export const fitsLibrary = (text: string) => text.length <= LIBRARY_LIMITS.content

export const formatSeconds = (seconds: number) => (seconds < 60 ? `${seconds} s` : `${Math.floor(seconds / 60)} min${seconds % 60 ? ` ${seconds % 60} s` : ''}`)
export { clip }
