import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { http, TIMEOUT } from '../../lib/http'
import type { Instant, Uuid } from '../../types/api'

export type AttributeType = 'PILLAR' | 'RECURRING_THEME' | 'CONTENT_FORMAT' | 'TONE_STYLE' | 'AUDIENCE_HYPOTHESIS' | 'COVERED_TOPIC' | 'CONTENT_GAP'
export type Confidence = 'HIGH' | 'MEDIUM' | 'LOW'

export interface Attribute {
  id: Uuid
  attributeType: AttributeType
  label: string
  description: string | null
  confidence: Confidence
  hypothesis: boolean
  evidenceSummary: string | null
  source: 'CREATOR_PROFILE' | 'YOUTUBE_CONTENT_ANALYSIS' | 'CREATOR_MANUAL_EDIT'
  reviewStatus: 'PENDING_REVIEW' | 'ACCEPTED' | 'EDITED' | 'REJECTED'
}

export interface BrandBrain {
  exists: boolean
  channelName: string | null
  analysisSummary: string | null
  lastAnalyzedAt: Instant | null
  pendingAttributes: Attribute[]
  activeAttributes: Attribute[]
  rejectedAttributes: Attribute[]
  analyzedVideos: { id: Uuid; videoTitle: string; publishedAt: Instant | null }[]
}

export interface AnalyzeResponse {
  analysisPerformed: boolean
  videosAnalyzedCount: number
  attributesGeneratedCount: number
  limitations: string[]
}

export const ATTRIBUTE_LIMITS = { label: 200, description: 1000 }

export const attributeTypes: { value: AttributeType; label: string; group: string }[] = [
  { value: 'PILLAR', label: 'Content pillar', group: 'Content pillars' },
  { value: 'RECURRING_THEME', label: 'Recurring theme', group: 'Recurring themes' },
  { value: 'CONTENT_FORMAT', label: 'Format', group: 'Formats' },
  { value: 'TONE_STYLE', label: 'Tone and style', group: 'Tone and style' },
  { value: 'AUDIENCE_HYPOTHESIS', label: 'Audience guess', group: 'Audience guesses' },
  { value: 'COVERED_TOPIC', label: 'Covered topic', group: 'Topics already covered' },
  { value: 'CONTENT_GAP', label: 'Content gap', group: 'Gaps to explore' },
]
export const attributeTypeLabel = (type: AttributeType) => attributeTypes.find((t) => t.value === type)?.label ?? type
export const confidenceLabel: Record<Confidence, string> = { HIGH: 'High confidence', MEDIUM: 'Medium confidence', LOW: 'Low confidence' }

export const useBrandBrain = () =>
  useQuery({ queryKey: ['brand-brain'], queryFn: async () => (await http.get<BrandBrain>('/api/brand-brain')).data })

export type Review =
  | { action: 'ACCEPT' | 'REJECT' }
  | { action: 'EDIT'; label: string; description: string; hypothesis: boolean }

export function useBrandBrainMutations() {
  const client = useQueryClient()
  const onSuccess = () => client.invalidateQueries({ queryKey: ['brand-brain'] })
  return {
    review: useMutation({ mutationFn: ({ id, body }: { id: Uuid; body: Review }) => http.patch(`/api/brand-brain/items/${id}`, body), onSuccess }),
    add: useMutation({
      mutationFn: (body: { attributeType: AttributeType; label: string; description: string | null; hypothesis: boolean }) => http.post('/api/brand-brain/items', body),
      onSuccess,
    }),
  }
}

export const analyzeBrandBrain = async (body: { accountId: Uuid; includeUnlisted: boolean; forceRefresh: boolean }, signal: AbortSignal) =>
  (await http.post<AnalyzeResponse>('/api/generations/brand-brain/analyze', body, { timeout: TIMEOUT.ai, signal })).data
