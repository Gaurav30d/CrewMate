import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { clearLocalWork, readDraft, useDraft, writeDraft } from './drafts'
import { runGeneration, useGeneration } from './generation'
import { endSession, getSession, startSession } from './session'

const ana = { id: 'ana', name: 'Ana', email: 'ana@example.test' } as never
const ben = { id: 'ben', name: 'Ben', email: 'ben@example.test' } as never

beforeEach(() => {
  vi.useFakeTimers()
  startSession(ana, 'token', 900)
})
afterEach(() => {
  endSession()
  localStorage.clear()
  vi.useRealTimers()
})

describe('session', () => {
  it('expires after 15 minutes, keeping the person and their drafts but not the token', () => {
    writeDraft('idea', { title: 'Half a thought' })
    vi.advanceTimersByTime(900_000)
    expect(getSession()).toMatchObject({ status: 'expired', token: null, user: { id: 'ana' } })
    expect(readDraft('idea')).toEqual({ title: 'Half a thought' })
  })
  it('removes drafts on sign-out', () => {
    writeDraft('idea', { title: 'Private' })
    endSession()
    expect(Object.keys(localStorage)).toEqual([])
  })
  it('keeps each person’s drafts apart', () => {
    writeDraft('idea', { title: 'Ana’s' })
    startSession(ben, 'token', 900)
    expect(readDraft('idea')).toBeNull()
    clearLocalWork('ben')
    startSession(ana, 'token', 900)
    expect(readDraft('idea')).toEqual({ title: 'Ana’s' })
  })
})

describe('useDraft', () => {
  const saved = { title: 'Saved', notes: '' }
  it('stores changes, restores them, and forgets them when they are undone', () => {
    const first = renderHook(() => useDraft('task', saved))
    act(() => first.result.current.update({ notes: 'More' }))
    first.unmount()
    const second = renderHook(() => useDraft('task', saved))
    expect(second.result.current).toMatchObject({ value: { title: 'Saved', notes: 'More' }, dirty: true, restored: true })
    act(() => second.result.current.update({ notes: '' }))
    expect(second.result.current.dirty).toBe(false)
    expect(readDraft('task')).toBeNull()
  })
})

describe('AI results', () => {
  it('survive leaving the page, and are kept in the browser', async () => {
    const page = renderHook(() => useGeneration<string>('hooks'))
    let finish!: (text: string) => void
    act(() => page.result.current.run('My idea', () => new Promise((resolve) => (finish = resolve))))
    expect(page.result.current.running).toBe(true)
    page.unmount()
    await act(async () => finish('A hook'))
    const again = renderHook(() => useGeneration<string>('hooks'))
    expect(again.result.current).toMatchObject({ running: false, stored: { result: 'A hook', label: 'My idea' } })
  })
  it('never reach the next person to sign in', async () => {
    let finish!: (text: string) => void
    void runGeneration('script', 'Ana’s idea', () => new Promise<string>((resolve) => (finish = resolve)))
    startSession(ben, 'token', 900)
    await act(async () => finish('Ana’s script'))
    expect(renderHook(() => useGeneration<string>('script')).result.current.stored).toBeNull()
    expect(readDraft('result.script')).toBeNull()
  })
  it('keep the previous result when a new attempt fails', async () => {
    await act(() => runGeneration('repurpose', 'x', async () => 'First'))
    await act(() => runGeneration('repurpose', 'x', () => Promise.reject(new Error('boom'))))
    const { stored, error } = renderHook(() => useGeneration<string>('repurpose')).result.current
    expect(stored?.result).toBe('First')
    expect(error?.message).toBe('Something went wrong. Please try again.')
  })
})
