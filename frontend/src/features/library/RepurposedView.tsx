import { openingLine } from '../../lib/opening'
import type { RepurposedFields } from './api'
import { hashtagLine } from './text'

export function RepurposedView({ item }: { item: RepurposedFields }) {
  return (
    <div className="max-w-[720px]">
      <h3 className="text-section">{item.title}</h3>
      {openingLine(item.hook, item.sections) && <p className="mt-2 text-read font-medium">{item.hook}</p>}
      {item.sections?.map((section, i) => (
        <div key={i} className="mt-4">
          <p className="font-semibold">{section.label}</p>
          <p className="whitespace-pre-line">{section.spokenText}</p>
          {section.visualSuggestion && <p className="mt-1 text-ink-muted">On screen: {section.visualSuggestion}</p>}
        </div>
      ))}
      {item.body && <p className="mt-4 whitespace-pre-line">{item.body}</p>}
      {item.caption && (
        <p className="mt-4 whitespace-pre-line">
          <span className="text-ink-muted">Caption: </span>
          {item.caption}
        </p>
      )}
      <p className="mt-4">{item.callToAction}</p>
      {!!item.hashtags?.length && <p className="mt-2 text-ink-muted">{hashtagLine(item.hashtags)}</p>}
    </div>
  )
}
