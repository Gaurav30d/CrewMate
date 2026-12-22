import { cleanup } from '@testing-library/react'
import { afterEach, vi } from 'vitest'

// Newer Node versions define their own `localStorage`, which hides the one from jsdom.
const { jsdom } = globalThis as unknown as { jsdom: { window: Window } }
Object.defineProperty(globalThis, 'localStorage', { value: jsdom.window.localStorage, configurable: true })

afterEach(() => {
  cleanup()
  localStorage.clear()
  sessionStorage.clear()
})

window.matchMedia ??= vi.fn((query: string) => ({
  matches: false,
  media: query,
  onchange: null,
  addEventListener: vi.fn(),
  removeEventListener: vi.fn(),
  addListener: vi.fn(),
  removeListener: vi.fn(),
  dispatchEvent: vi.fn(),
}))
