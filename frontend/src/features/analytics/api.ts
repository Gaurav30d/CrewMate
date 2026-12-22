import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { http, TIMEOUT } from '../../lib/http'
import type { Instant, LocalDate, Uuid } from '../../types/api'

export interface SocialAccount {
  accountId: Uuid
  platform: 'YOUTUBE'
  externalAccountName: string
  externalAccountUrl: string | null
  connectionStatus: 'ACTIVE' | 'NEEDS_REAUTH' | 'REVOKED' | 'DISCONNECTED'
  createdAt: Instant
  updatedAt: Instant
}

export interface Metrics {
  views: number
  estimatedMinutesWatched: number
  averageViewDurationSeconds: number
  likes: number
  comments: number
  shares: number
  subscribersGained: number
  subscribersLost: number
}

export type DailyMetrics = Metrics & { date: LocalDate }

interface Period {
  startDate: LocalDate
  endDate: LocalDate
}

export interface ChannelAnalytics extends Period {
  channelName: string
  summary: Metrics
  dailyMetrics: DailyMetrics[]
}

export interface Video {
  videoId: string
  title: string
  description: string | null
  thumbnailUrl: string | null
  publishedAt: Instant | null
  durationSeconds: number | null
  privacyStatus: string | null
}

export interface VideoPage extends Period {
  items: (Video & { analytics: Metrics })[]
  nextPageToken: string | null
  totalResults: number
}

export interface VideoAnalytics extends Period {
  video: Video
  summary: Metrics
  dailyMetrics: DailyMetrics[]
}

export interface CoachReport {
  accountId: Uuid
  channelName: string
  selectedMonth: string
  currentPeriod: Period
  previousPeriod: Period
  performanceAssessment: { trend: 'IMPROVED' | 'DECLINED' | 'STABLE' | 'MIXED' | 'INSUFFICIENT_DATA'; summary: string; keyEvidence: string[] }
  strengths: { title: string; explanation: string; supportingEvidence: string }[]
  improvementOpportunities: { title: string; explanation: string; supportingEvidence: string; practicalAction: string }[]
  recommendations: { title: string; description: string; reason: string; priority: 'HIGH' | 'MEDIUM' | 'LOW'; supportingEvidence: string; nextStep: string }[]
  nextVideoIdeas: { suggestedTitle: string; concept: string; suggestedHook: string; whyWorthTesting: string; observedSignal: string }[]
  analysisLimitations: string[]
}

export const useAccounts = () =>
  useQuery({
    queryKey: ['accounts'],
    queryFn: async () => (await http.get<SocialAccount[]>('/api/integrations/accounts', { params: { platform: 'YOUTUBE' } })).data,
  })

/** Leaves CrewMate for Google's consent page, which returns to Settings. */
export async function connectYouTube() {
  const { data } = await http.post<{ authorizationUrl: string }>('/api/integrations/youtube/oauth/authorization-url')
  const url = new URL(data.authorizationUrl)
  if (url.origin !== 'https://accounts.google.com') throw new Error('Unexpected authorization address')
  window.location.assign(url)
}

export function useRefreshAccount() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (accountId: Uuid) => http.post(`/api/integrations/accounts/${accountId}/refresh`, undefined, { timeout: TIMEOUT.analytics }),
    onSuccess: () => Promise.all([client.invalidateQueries({ queryKey: ['accounts'] }), client.invalidateQueries({ queryKey: ['analytics'] })]),
    onError: () => client.invalidateQueries({ queryKey: ['accounts'] }),
  })
}

const base = (accountId: Uuid) => `/api/integrations/accounts/${accountId}/analytics`
/** Matches the server's own 15-minute cache. */
const options = { staleTime: 15 * 60_000 }
const config = (params: object) => ({ params, timeout: TIMEOUT.analytics })

export const useChannelAnalytics = (accountId: Uuid | undefined, period: Period) =>
  useQuery({
    queryKey: ['analytics', 'channel', accountId, period],
    queryFn: async () => (await http.get<ChannelAnalytics>(`${base(accountId!)}/channel`, config(period))).data,
    enabled: !!accountId,
    ...options,
  })

export const useVideos = (accountId: Uuid | undefined, period: Period) =>
  useInfiniteQuery({
    queryKey: ['analytics', 'videos', accountId, period],
    queryFn: async ({ pageParam }) =>
      (await http.get<VideoPage>(`${base(accountId!)}/videos`, config({ ...period, pageToken: pageParam || undefined, size: 10 }))).data,
    initialPageParam: '',
    getNextPageParam: (last) => last.nextPageToken || undefined,
    enabled: !!accountId,
    ...options,
  })

export const useVideoAnalytics = (accountId: Uuid | undefined, videoId: string, period: Period) =>
  useQuery({
    queryKey: ['analytics', 'video', accountId, videoId, period],
    queryFn: async () => (await http.get<VideoAnalytics>(`${base(accountId!)}/videos/${encodeURIComponent(videoId)}`, config(period))).data,
    enabled: !!accountId,
    ...options,
  })

export const requestCoachReport = async (body: { accountId: Uuid; month: string }, signal: AbortSignal) =>
  (await http.post<CoachReport>('/api/generations/performance-coach', body, { timeout: TIMEOUT.ai, signal })).data
