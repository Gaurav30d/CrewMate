import axios from 'axios'
import { ApiError, toApiError } from './apiError'
import { expireSession, getSession } from './session'
import type { PagedResponse } from '../types/api'

export const TIMEOUT = { normal: 15_000, analytics: 30_000, ai: 125_000 }

export const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8090',
  timeout: TIMEOUT.normal,
})

const isPublic = (url = '') => url === '/api/auth/login' || url === '/api/auth/register'

http.interceptors.request.use((config) => {
  if (isPublic(config.url)) return config
  const { token, status } = getSession()
  if (!token) throw new ApiError(401, status === 'expired' ? 'Your session ended. Sign in to continue.' : 'Please sign in.')
  config.headers.Authorization = `Bearer ${token}`
  return config
})

http.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const apiError = toApiError(error)
    // On sign-in, 401 means a wrong password, not an ended session.
    const url = axios.isAxiosError(error) ? error.config?.url : undefined
    const sentToken = axios.isAxiosError(error) ? error.config?.headers.Authorization : undefined
    if (apiError.status === 401 && !isPublic(url) && sentToken === `Bearer ${getSession().token}`) expireSession()
    return Promise.reject(apiError)
  },
)

/** Reads every page of a list. Only for lists that are small by nature, such as one week or open tasks. */
export async function fetchAll<T>(load: (page: number, size: number) => Promise<PagedResponse<T>>, maxPages = 10) {
  const items: T[] = []
  for (let page = 0; page < maxPages; page += 1) {
    const result = await load(page, 100)
    items.push(...result.content)
    if (result.last) break
  }
  return items
}
