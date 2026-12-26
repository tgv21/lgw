// "Jour tamisé": a choice of the player, kept in this browser. The days of the game are then less bright, dark enough
// for tired eyes, and still told apart from the nights (`data-day="dim"`, see style.css).

import { ref } from 'vue'

const KEY = 'lgw.dimDay'

function saved(): boolean {
  try {
    return localStorage.getItem(KEY) === 'true'
  } catch {
    return false
  }
}

export const dimDay = ref(saved())

function apply(): void {
  if (dimDay.value) document.documentElement.dataset.day = 'dim'
  else delete document.documentElement.dataset.day
}
apply()

export function toggleDimDay(): void {
  dimDay.value = !dimDay.value
  apply()
  try {
    localStorage.setItem(KEY, String(dimDay.value))
  } catch {
    // Not kept for the next visit, that is all.
  }
}
