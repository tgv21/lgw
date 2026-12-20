// Dev login (backend `dev` profile only): the player chosen in this browser tab.
// Kept in sessionStorage, so each tab can be a different player.

const KEY = 'lgw.devUser'

export const devUser = {
  /** @returns {{id: string, name: string} | null} */
  get() {
    try {
      const value = sessionStorage.getItem(KEY)
      return value ? JSON.parse(value) : null
    } catch {
      return null
    }
  },
  set(user) {
    sessionStorage.setItem(KEY, JSON.stringify(user))
  },
  clear() {
    sessionStorage.removeItem(KEY)
  },
}

/** Turns a name into a dev login id: letters, digits, - and _ only, at most 32. */
export function devIdOf(name) {
  return name
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9_-]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 32)
}
