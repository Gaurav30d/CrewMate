import { queryClient } from '../../lib/queryClient'
import { http } from '../../lib/http'
import { endSession, startSession } from '../../lib/session'
import type { User } from '../../types/api'

interface LoginResponse {
  accessToken: string
  tokenType: string
  expiresIn: number
  user: User
}

export async function login(email: string, password: string) {
  const { data } = await http.post<LoginResponse>('/api/auth/login', { email, password })
  startSession(data.user, data.accessToken, data.expiresIn)
  return data.user
}

/** Registration returns no token, so a new account signs in straight away. */
export async function register(name: string, email: string, password: string) {
  await http.post<User>('/api/auth/register', { name, email, password })
  return login(email, password)
}

export function signOut() {
  endSession()
  queryClient.clear()
}
