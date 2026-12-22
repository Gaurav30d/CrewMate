import { QueryClient } from '@tanstack/react-query'
import { toApiError } from './apiError'

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      // One retry, and only when the failure could pass by itself.
      retry: (failures, error) => failures < 1 && toApiError(error).isTransient,
    },
    // Writes and AI requests are never repeated on the user's behalf.
    mutations: { retry: false },
  },
})
