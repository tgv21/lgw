// Short messages shown at the bottom of the screen (errors of the backend, confirmations).

import { reactive } from 'vue'

export type ToastKind = 'info' | 'error'

export interface Toast {
  id: number
  message: string
  kind: ToastKind
}

export const toasts = reactive<Toast[]>([])
let nextId = 1

export function toast(message: string, kind: ToastKind = 'info', durationMs = 4000): void {
  const id = nextId++
  toasts.push({ id, message, kind })
  setTimeout(() => dismiss(id), durationMs)
}

export function toastError(error: unknown): void {
  const { detail, message } = (error ?? {}) as { detail?: string; message?: string }
  toast(detail || message || 'Une erreur est survenue.', 'error', 6000)
}

export function dismiss(id: number): void {
  const index = toasts.findIndex((t) => t.id === id)
  if (index >= 0) toasts.splice(index, 1)
}
