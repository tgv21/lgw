// The dimmed colors: a blue day instead of the bright one, and a darker night (`<html data-dim>`, see style.css). The
// days are still told apart from the nights. The dark mode of the system decides, until the player turns the switch:
// their choice is then kept in this browser.

import { ref } from 'vue'

const KEY = 'lgw.dim'

/** What the player chose; `null` if they never did. */
function chosen(): boolean | null {
  try {
    const value = localStorage.getItem(KEY)
    return value === null ? null : value === 'true'
  } catch {
    return null
  }
}

const systemDark = typeof window.matchMedia === 'function' ? window.matchMedia('(prefers-color-scheme: dark)') : null

export const dim = ref(chosen() ?? systemDark?.matches ?? false)

function set(value: boolean): void {
  dim.value = value
  document.documentElement.toggleAttribute('data-dim', value)
}
set(dim.value)

// The system may change on its own (dark in the evening).
systemDark?.addEventListener('change', (event) => {
  if (chosen() === null) set(event.matches)
})

export function toggleDim(): void {
  set(!dim.value)
  try {
    localStorage.setItem(KEY, String(dim.value))
  } catch {
    // Not kept for the next visit, that is all.
  }
}
