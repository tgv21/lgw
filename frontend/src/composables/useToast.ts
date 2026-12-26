// Short messages shown at the bottom of the screen (errors of the backend, confirmations).

import { reactive } from 'vue'
import type { IconName } from '../lib/icons'

export type ToastKind = 'info' | 'error'

export interface Toast {
  id: number
  message: string
  kind: ToastKind
  icon?: IconName
}

export const toasts = reactive<Toast[]>([])
let nextId = 1

export function toast(message: string, icon?: IconName): void {
  show({ message, kind: 'info', icon }, 4000)
}

function show(content: Omit<Toast, 'id'>, durationMs: number): void {
  const id = nextId++
  toasts.push({ id, ...content })
  setTimeout(() => dismiss(id), durationMs)
}

export function toastError(error: unknown): void {
  const { detail, message } = (error ?? {}) as { detail?: string; message?: string }
  show({ message: detail || message || 'Une erreur est survenue.', kind: 'error', icon: 'warning' }, 6000)
}

export function dismiss(id: number): void {
  const index = toasts.findIndex((t) => t.id === id)
  if (index >= 0) toasts.splice(index, 1)
}
