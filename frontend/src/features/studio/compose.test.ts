import { describe, expect, it } from 'vitest'
import { IDEA_LIMITS } from '../ideas/api'
import { clip, generatedToIdea, scriptToText } from './compose'

describe('saving AI results', () => {
  it('fits a long suggestion into what the vault accepts', () => {
    const long = 'x'.repeat(5000)
    const idea = generatedToIdea({ title: long, coreConcept: long, description: long, openingHookAngle: long, suggestedFormat: 'Short', contentCategory: long } as never)
    expect(idea.title.length).toBeLessThanOrEqual(IDEA_LIMITS.title)
    expect(idea.description.length).toBeLessThanOrEqual(IDEA_LIMITS.description)
    expect(idea.category!.length).toBeLessThanOrEqual(IDEA_LIMITS.category)
  })
  it('leaves short text alone', () => expect(clip('short', 10)).toBe('short'))
  it('writes a script out in the order it is spoken', () => {
    const text = scriptToText({ title: 'T', hook: 'Hook', sections: [{ label: 'One', spokenText: 'Say this', visualSuggestion: 'Kettle' }], callToAction: 'Try it', estimatedDurationSeconds: 30 } as never)
    expect(text).toBe('Hook\n\n[One]\nSay this\n(On screen: Kettle)\n\n[Call to action]\nTry it')
  })
  it('does not say the hook twice when the first section repeats it', () => {
    const text = scriptToText({ hook: 'Hook.', sections: [{ label: 'One', spokenText: 'Hook. And more.', visualSuggestion: null }], callToAction: 'Go' } as never)
    expect(text.match(/Hook/g)).toHaveLength(1)
  })
})
