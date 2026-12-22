import { useCallback, useMemo, useSyncExternalStore } from 'react'
import { toApiError, type ApiError } from './apiError'
import { readDraft, removeDraft, writeDraft } from './drafts'
import { getSession, subscribeSession } from './session'

/**
 * AI requests take up to a minute and the backend does not store their results. They run here, outside
 * React, so leaving the page neither cancels a request nor loses what it returned.
 */
interface Stored<R> {
  result: R
  /** What the result was made from, shown above it. */
  label: string
  /** Output index -> id of the record it was saved as. */
  saved: Record<string, string>
}

export interface Generation<R> {
  running: boolean
  startedAt: number
  error: ApiError | null
  stored: Stored<R> | null
}

const jobs = new Map<string, Generation<unknown>>()
const controllers = new Map<string, AbortController>()
const listeners = new Set<() => void>()
let owner = getSession().user?.id

const draftKey = (tool: string) => `result.${tool}`
const emit = () => listeners.forEach((notify) => notify())

// Another person signing in, or signing out, must never see or receive this person's results.
subscribeSession(() => {
  const user = getSession().user?.id
  if (user === owner) return
  owner = user
  controllers.forEach((controller) => controller.abort())
  controllers.clear()
  jobs.clear()
  emit()
})

function get<R>(tool: string): Generation<R> {
  let job = jobs.get(tool)
  if (!job) {
    job = { running: false, startedAt: 0, error: null, stored: readDraft<Stored<unknown>>(draftKey(tool)) }
    jobs.set(tool, job)
  }
  return job as Generation<R>
}

function set<R>(tool: string, patch: Partial<Generation<R>>) {
  jobs.set(tool, { ...get<R>(tool), ...patch })
  emit()
}

export async function runGeneration<R>(tool: string, label: string, request: (signal: AbortSignal) => Promise<R>) {
  controllers.get(tool)?.abort()
  const controller = new AbortController()
  controllers.set(tool, controller)
  set<R>(tool, { running: true, startedAt: Date.now(), error: null })
  try {
    const result = await request(controller.signal)
    if (controller.signal.aborted) return
    const stored = { result, label, saved: {} }
    writeDraft(draftKey(tool), stored)
    set<R>(tool, { running: false, stored })
  } catch (error) {
    if (!controller.signal.aborted) set<R>(tool, { running: false, error: toApiError(error) })
  }
}

export function useGeneration<R>(tool: string) {
  const job = useSyncExternalStore(
    useCallback((listener: () => void) => {
      listeners.add(listener)
      return () => {
        listeners.delete(listener)
      }
    }, []),
    () => get<R>(tool),
  )
  const actions = useMemo(
    () => ({
      run: (label: string, request: (signal: AbortSignal) => Promise<R>) => void runGeneration(tool, label, request),
      stop: () => {
        controllers.get(tool)?.abort()
        set<R>(tool, { running: false })
      },
      clear: () => {
        removeDraft(draftKey(tool))
        set<R>(tool, { stored: null, error: null })
      },
      markSaved: (ids: Record<string, string>) => {
        const { stored } = get<R>(tool)
        if (!stored) return
        const next = { ...stored, saved: { ...stored.saved, ...ids } }
        writeDraft(draftKey(tool), next)
        set<R>(tool, { stored: next })
      },
    }),
    [tool],
  )
  return { ...job, ...actions }
}
