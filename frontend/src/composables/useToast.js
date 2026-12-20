// Short messages shown at the bottom of the screen (errors of the backend, confirmations).

import { reactive } from 'vue'

export const toasts = reactive([])
let nextId = 1

export function toast(message, kind = 'info', durationMs = 4000) {
  const id = nextId++
  toasts.push({ id, message, kind })
  setTimeout(() => dismiss(id), durationMs)
}

export function toastError(error) {
  toast(error?.detail || error?.message || 'Une erreur est survenue.', 'error', 6000)
}

export function dismiss(id) {
  const index = toasts.findIndex((t) => t.id === id)
  if (index >= 0) toasts.splice(index, 1)
}
