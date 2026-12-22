import { useSyncExternalStore } from 'react'
import type { User } from '../types/api'
import { clearLocalWork } from './drafts'

/**
 * The backend issues a 15-minute token and no refresh token. When it runs out the session becomes
 * `expired`, not signed out: the user and their unsaved work stay, and ReauthDialog asks for the password.
 */
export interface Session {
  status: 'anonymous' | 'active' | 'expired'
  user: User | null
  token: string | null
  expiresAt: number
}

const KEY = 'crewmate.session'
const ANONYMOUS: Session = { status: 'anonymous', user: null, token: null, expiresAt: 0 }
/** Expire slightly early so a request never leaves with a token that dies on the way. */
const EARLY_MS = 5_000

const listeners = new Set<() => void>()
let timer: ReturnType<typeof setTimeout> | undefined
let session: Session = read()
schedule()

function read(): Session {
  try {
    const saved = JSON.parse(sessionStorage.getItem(KEY) ?? 'null') as Session | null
    if (!saved?.user || !saved.expiresAt) return ANONYMOUS
    return saved.token && saved.expiresAt > Date.now()
      ? { ...saved, status: 'active' }
      : { ...saved, token: null, status: 'expired' }
  } catch {
    return ANONYMOUS
  }
}

function set(next: Session) {
  session = next
  try {
    if (next.status === 'anonymous') sessionStorage.removeItem(KEY)
    else sessionStorage.setItem(KEY, JSON.stringify(next))
  } catch {
    // Storage can be unavailable; the session then lasts until the page is closed.
  }
  schedule()
  listeners.forEach((notify) => notify())
}

function schedule() {
  clearTimeout(timer)
  if (session.status === 'active') {
    timer = setTimeout(expireSession, Math.max(0, session.expiresAt - Date.now()))
  }
}

export const getSession = () => session

export function startSession(user: User, token: string, expiresInSeconds: number) {
  set({ status: 'active', user, token, expiresAt: Date.now() + expiresInSeconds * 1000 - EARLY_MS })
}

export function expireSession() {
  if (session.status === 'active') set({ ...session, status: 'expired', token: null })
}

/** Deliberate sign-out: nothing of this person's work may remain for the next one. */
export function endSession() {
  if (session.user) clearLocalWork(session.user.id)
  set(ANONYMOUS)
}

export function subscribeSession(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

export const useSession = () => useSyncExternalStore(subscribeSession, getSession)
