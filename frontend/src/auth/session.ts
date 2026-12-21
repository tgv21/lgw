// The logged-in player, shared by the whole app.

import { reactive } from 'vue'
import { api } from '../api/lgw'
import type { AuthOptions, User } from '../api/types'
import { devIdOf, devUser } from './devUser'

interface Session {
  user: User | null
  /** How one can log in. */
  options: AuthOptions
  /** The first check (who is logged in?) is done. */
  ready: boolean
}

export const session = reactive<Session>({
  user: null,
  options: { discord: true, devLogin: false },
  ready: false,
})

/** Asks the backend who is logged in (session cookie, or dev login of this tab). */
export async function loadSession(): Promise<User | null> {
  try {
    session.options = await api.authOptions()
  } catch {
    // Older backend or backend down: keep the Discord login.
  }
  try {
    session.user = await api.me()
  } catch {
    session.user = null
  }
  session.ready = true
  return session.user
}

/** Full-page redirect to the Discord login; the backend sends the browser back to the app. */
export function loginWithDiscord(): void {
  window.location.assign('/oauth2/authorization/discord')
}

/** Dev login: this tab plays as `name`. */
export async function loginAsDev(name: string): Promise<User | null> {
  const id = devIdOf(name)
  if (!id) {
    throw new Error('Choisis un nom avec au moins une lettre ou un chiffre.')
  }
  devUser.set({ id, name: name.trim() })
  return loadSession()
}

export async function logout(): Promise<void> {
  if (devUser.get()) {
    devUser.clear()
  } else {
    try {
      await api.logout()
    } catch {
      // Already logged out.
    }
  }
  session.user = null
}
