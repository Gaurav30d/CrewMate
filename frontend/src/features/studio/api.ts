import { http, TIMEOUT } from '../../lib/http'
import type { Uuid } from '../../types/api'
import type { Platform, RepurposedFields, ScriptSection, SourceType } from '../library/api'

/** Who the content is for. Optional except `niche`, which hooks and scripts require. */
export interface CreatorContext {
  niche: string
  targetAudience: string
  brandVoice: string
  language: string
}

export const STUDIO_LIMITS = { idea: 1000, hook: 500, niche: 150, targetAudience: 300, brandVoice: 500, language: 50, instructions: 500, format: 100, sourceTitle: 200, sourceContent: 10_000, platform: 100 }

export interface GeneratedIdea {
  title: string
  coreConcept: string
  description: string
  contentCategory: string
  contentPillar: string | null
  targetAudience: string
  openingHookAngle: string
  suggestedFormat: string
  fitRationale: string
  relatedBrandBrainAttributes: string[]
  confidence: 'HIGH' | 'MEDIUM' | 'LOW'
}

export interface IdeasResult {
  ideas: GeneratedIdea[]
  contextSummary: {
    hasCreatorProfile: boolean
    activeBrandBrainAttributesCount: number
    recentVideosCount: number
    existingIdeasCount: number
  }
  limitations: string[]
}

export interface HooksResult {
  hooks: { index: number; angle: string; hook: string }[]
}

export interface ScriptResult {
  title: string
  hook: string
  sections: ScriptSection[]
  callToAction: string
  estimatedDurationSeconds: number
}

export interface RepurposeResult {
  sourceLibraryItemId: Uuid | null
  sourceType: SourceType | null
  sourceTitle: string | null
  outputs: (RepurposedFields & { platform: Platform })[]
}

const generate =
  <Body extends object, Result>(path: string) =>
  async (body: Body, signal: AbortSignal) =>
    (await http.post<Result>(`/api/generations/${path}`, body, { timeout: TIMEOUT.ai, signal })).data

export const generateIdeas = generate<
  { ideaCount: number; language?: string; instructions?: string; preferredFormat?: string; accountId?: Uuid },
  IdeasResult
>('ideas')

export const generateHooks = generate<
  { idea: string; niche: string; targetAudience?: string; brandVoice?: string; language?: string; hookCount: number },
  HooksResult
>('hooks')

export const generateScript = generate<
  { idea: string; hook: string; niche: string; targetAudience?: string; brandVoice?: string; language?: string; platform?: string; durationSeconds: number },
  ScriptResult
>('scripts')

export const repurpose = generate<
  {
    libraryItemId?: Uuid
    sourceType?: SourceType
    sourceTitle?: string
    sourceContent?: string
    targetPlatforms: Platform[]
    niche?: string
    targetAudience?: string
    brandVoice?: string
    language?: string
    additionalInstructions?: string
  },
  RepurposeResult
>('repurpose')
