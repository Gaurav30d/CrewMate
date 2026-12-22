import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toApiError } from '../../lib/apiError'
import { http } from '../../lib/http'
import type { Instant } from '../../types/api'

export interface ProfileRequest {
  bio: string | null
  niche: string
  language: string
  targetAudience: string
  contentPillars: string[]
  brandVoice: string
  brandPreferences: string | null
}

export interface Profile extends ProfileRequest {
  id: string
  updatedAt: Instant
}

export const PROFILE_LIMITS = { bio: 1000, niche: 150, language: 50, targetAudience: 300, pillar: 100, pillars: 10, brandVoice: 500, brandPreferences: 1000 }

/** `null` means the creator hasn't written a profile, which is normal and not an error. */
export const useProfile = () =>
  useQuery({
    queryKey: ['profile'],
    queryFn: async () => {
      try {
        return (await http.get<Profile>('/api/profiles/me')).data
      } catch (error) {
        if (toApiError(error).status === 404) return null
        throw error
      }
    },
  })

export function useSaveProfile() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: async (body: ProfileRequest) => (await http.put<Profile>('/api/profiles/me', body)).data,
    onSuccess: (profile) => client.setQueryData(['profile'], profile),
  })
}
