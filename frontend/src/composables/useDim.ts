// The dimmed colors, a choice of the player kept in this browser: a blue day instead of the bright one, and a darker
// night (`<html data-dim>`, see style.css). The days are still told apart from the nights.

import { ref } from 'vue'

const KEY = 'lgw.dim'

function saved(): boolean {
  try {
    return localStorage.getItem(KEY) === 'true'
  } catch {
    return false
  }
}

export const dim = ref(saved())

function apply(): void {
  document.documentElement.toggleAttribute('data-dim', dim.value)
}
apply()

export function toggleDim(): void {
  dim.value = !dim.value
  apply()
  try {
    localStorage.setItem(KEY, String(dim.value))
  } catch {
    // Not kept for the next visit, that is all.
  }
}
