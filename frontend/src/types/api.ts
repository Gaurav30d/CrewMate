/** Shapes shared by every CrewMate service. Feature types live beside their feature. */
export type Uuid = string
/** ISO-8601 instant in UTC. */
export type Instant = string
/** YYYY-MM-DD */
export type LocalDate = string

export interface PagedResponse<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  last: boolean
}

export interface ApiErrorBody {
  timestamp: Instant
  status: number
  error: string
  message: string
  path: string
}

export interface User {
  id: Uuid
  name: string
  email: string
}
