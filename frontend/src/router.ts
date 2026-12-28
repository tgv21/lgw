import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { loadSession, session } from './auth/session'
import LoginView from './views/LoginView.vue'
import LobbiesView from './views/LobbiesView.vue'
import LobbyView from './views/LobbyView.vue'
import GameView from './views/GameView.vue'

declare module 'vue-router' {
  interface RouteMeta {
    /** Reachable without being logged in. */
    public?: boolean
  }
}

export const routes: RouteRecordRaw[] = [
  { path: '/login', name: 'login', component: LoginView, meta: { public: true } },
  { path: '/', name: 'lobbies', component: LobbiesView },
  { path: '/lobbies/:id', name: 'lobby', component: LobbyView, props: true },
  { path: '/games/:id', name: 'game', component: GameView, props: true },
  { path: '/:pathMatch(.*)*', redirect: '/' },
]

export const router = createRouter({
  history: createWebHistory(),
  routes,
})

// Every page but the login needs a logged-in player.
router.beforeEach(async (to) => {
  if (!session.ready) {
    await loadSession()
  }
  if (!to.meta.public && !session.user) {
    return { name: 'login', query: to.fullPath === '/' ? {} : { redirect: to.fullPath } }
  }
  if (to.name === 'login' && session.user) {
    return typeof to.query.redirect === 'string' ? to.query.redirect : { name: 'lobbies' }
  }
  return true
})
