import { errorMessage, toApiError } from '../../lib/apiError'

export interface ToastItem {
  id: number
  message: string
  tone: 'info' | 'error'
  action?: { label: string; run: () => void }
}

let items: ToastItem[] = []
let nextId = 1
const listeners = new Set<() => void>()
const emit = (next: ToastItem[]) => {
  items = next
  listeners.forEach((notify) => notify())
}

export const toastStore = {
  get: () => items,
  subscribe: (listener: () => void) => {
    listeners.add(listener)
    return () => {
      listeners.delete(listener)
    }
  },
  dismiss: (id: number) => emit(items.filter((item) => item.id !== id)),
}

export function toast(message: string, action?: ToastItem['action']) {
  emit([...items.slice(-2), { id: nextId++, message, tone: 'info', action }])
}

export function toastError(error: unknown) {
  // The sign-in dialog already explains an ended session.
  if (toApiError(error).status === 401) return
  emit([...items.slice(-2), { id: nextId++, message: errorMessage(error), tone: 'error' }])
}
