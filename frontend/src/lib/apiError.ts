import { isAxiosError } from 'axios'
import type { ApiErrorBody } from '../types/api'

/** Every failed request becomes one of these. `status` is 0 when no response arrived. */
export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }

  get isTransient() {
    return this.status === 0 || this.status === 502 || this.status === 503 || this.status === 504
  }
}

export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error
  if (isAxiosError<ApiErrorBody>(error)) {
    if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT') {
      return new ApiError(504, 'This took too long. Please try again.')
    }
    if (!error.response) {
      return new ApiError(0, 'CrewMate can’t reach the server. Check your connection and try again.')
    }
    const message = error.response.data?.message
    return new ApiError(
      error.response.status,
      typeof message === 'string' && message ? message : 'Something went wrong. Please try again.',
    )
  }
  return new ApiError(-1, 'Something went wrong. Please try again.')
}

export const errorMessage = (error: unknown) => toApiError(error).message
