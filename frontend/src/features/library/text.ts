import { openingLine } from '../../lib/opening'
import type { RepurposedFields } from './api'

export const hashtagLine = (tags: string[]) => tags.map((tag) => (tag.startsWith('#') ? tag : `#${tag}`)).join(' ')

/** Plain text for pasting into the app where it will be posted. */
export const repurposedToText = (item: RepurposedFields) =>
  [
    openingLine(item.hook, item.sections),
    ...(item.sections ?? []).map((s) => [`[${s.label}]`, s.spokenText, s.visualSuggestion && `(On screen: ${s.visualSuggestion})`].filter(Boolean).join('\n')),
    item.body,
    item.caption,
    item.callToAction,
    hashtagLine(item.hashtags ?? []),
  ]
    .filter(Boolean)
    .join('\n\n')
