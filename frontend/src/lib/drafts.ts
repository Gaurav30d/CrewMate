import { useCallback, useState } from 'react'
import { getSession } from './session'

/**
 * Unsaved work, kept in this browser per user so that it survives a reload or an expired session.
 * Removed when the work is saved or discarded, and all at once on sign-out.
 */
const PREFIX = 'crewmate.draft.'
const userPrefix = (userId: string) => `${PREFIX}${userId}.`
const fullKey = (key: string) => userPrefix(getSession().user?.id ?? 'anonymous') + key

export function readDraft<T>(key: string): T | null {
  try {
    return JSON.parse(localStorage.getItem(fullKey(key)) ?? 'null') as T | null
  } catch {
    return null
  }
}

export function writeDraft(key: string, value: unknown) {
  try {
    localStorage.setItem(fullKey(key), JSON.stringify(value))
  } catch {
    // Full or unavailable storage must never stop someone from typing.
  }
}

export function removeDraft(key: string) {
  try {
    localStorage.removeItem(fullKey(key))
  } catch {
    // See writeDraft.
  }
}

export function clearLocalWork(userId: string) {
  try {
    Object.keys(localStorage)
      .filter((key) => key.startsWith(userPrefix(userId)))
      .forEach((key) => localStorage.removeItem(key))
  } catch {
    // See writeDraft.
  }
}

/**
 * Form state that saves itself as a draft while it differs from `saved`.
 * Mount the form with a `key` per record so that switching records starts fresh.
 */
export function useDraft<T extends object>(key: string, saved: T) {
  const [restored, setRestored] = useState(() => readDraft<T>(key) !== null)
  const [value, setValue] = useState<T>(() => ({ ...saved, ...readDraft<T>(key) }))
  const dirty = JSON.stringify(value) !== JSON.stringify(saved)

  const update = useCallback(
    (patch: Partial<T>) => {
      const next = { ...value, ...patch }
      setValue(next)
      if (JSON.stringify(next) === JSON.stringify(saved)) removeDraft(key)
      else writeDraft(key, next)
    },
    [key, saved, value],
  )

  const reset = useCallback(
    (to: T = saved) => {
      removeDraft(key)
      setRestored(false)
      setValue(to)
    },
    [key, saved],
  )

  return { value, update, reset, dirty, restored: restored && dirty }
}
