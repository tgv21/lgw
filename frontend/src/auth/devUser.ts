// Dev login (backend `dev` profile only): the player chosen in this browser tab.
// Kept in sessionStorage, so each tab can be a different player.

const KEY = 'lgw.devUser'

export interface DevUser {
  id: string
  name: string
}

export const devUser = {
  get(): DevUser | null {
    try {
      const value = sessionStorage.getItem(KEY)
      return value ? (JSON.parse(value) as DevUser) : null
    } catch {
      return null
    }
  },
  set(user: DevUser): void {
    sessionStorage.setItem(KEY, JSON.stringify(user))
  },
  clear(): void {
    sessionStorage.removeItem(KEY)
  },
}

/** Turns a name into a dev login id: letters, digits, - and _ only, at most 32. */
export function devIdOf(name: string): string {
  return name
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9_-]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 32)
}
