# lgw-frontend — Web client

Web client of Loup Garou World: Discord login, lobbies, and the game on the map.

- **Stack**: Vue 3, Vite, Tailwind CSS 4, Vue Router; tests with Vitest + Vue Test Utils
- **Communication**: backend REST API (see `backend/README.md`), read again every second (no push yet)

## Run

Requirements: Node.js 20+ (npm).

```bash
npm install
npm run dev        # http://localhost:5173
```

The core and the backend must run too (see their READMEs). In dev, Vite forwards `/api`, `/oauth2`
and `/login/oauth2` to the backend (`http://localhost:8080`, or `LGW_BACKEND_URL`): the browser only
talks to `localhost:5173`, so the session and CSRF cookies work without CORS.

### Log in

- **Discord** (backend without the `dev` profile): in the Discord developer portal, the redirect URI
  is `http://localhost:5173/login/oauth2/code/discord` (the Vite origin, since the login goes through
  the proxy). After login, the backend sends the browser back to `FRONTEND_URL` (`http://localhost:5173`).
- **Dev login** (backend with the `dev` profile): no Discord, type a player name. Each browser tab is a
  player (kept in `sessionStorage`), so a whole game can be played alone with a few tabs:

```powershell
java -jar core/target/lgw-core.jar 9000                                                         # terminal 1
cd backend; mvn spring-boot:run "-Dspring-boot.run.arguments=9000" "-Dspring-boot.run.profiles=dev"  # terminal 2
cd frontend; npm run dev                                                                         # terminal 3
```

The login page asks the backend which logins it offers (`GET /api/auth/options`).

## How a game goes

1. **Lobbies** (`/`): the open lobbies; create one on a map, or join one.
2. **Lobby** (`/lobbies/:id`): the members; the host chooses the map and the roles (automatic: one
   werewolf per 4 players). What prevents the start is listed (e.g. not enough players for the map);
   the host starts once it is empty, and every member is taken to the game.
3. **Game** (`/games/:id`): the map as a graph (places sized by capacity, `n/capacity`), the players on
   it, your role (werewolves see their pack). Click a place in dotted lines (linked to yours, not full)
   to go there, then wait 5 s before the next move. Any living player can kill another one from the
   player list (click twice to confirm). The roles are revealed at the end, with the winners.

The interface only avoids sending what would be refused; the backend and the core decide.

## Docker

```bash
docker build -t lgw-frontend .
docker run -p 5173:80 -e BACKEND_URL=http://backend:8080 lgw-frontend
```

The image builds the app (Node stage), then serves `dist/` with nginx
([`docker/default.conf.template`](docker/default.conf.template)): unknown paths fall back to
`index.html`, and `/api`, `/oauth2`, `/login/oauth2` go to `BACKEND_URL` with the browser's Host
header, like the Vite proxy. So the Discord redirect URI stays `http://localhost:5173/login/oauth2/code/discord`.
The whole project runs with `docker compose up` from the repository root.

## Build and tests

```bash
npm run build      # dist/
npm test           # Vitest, once
npm run test:watch
```

Run the tests with `npm test` (not `npx vitest` from Git Bash: a `c:` / `C:` drive-letter mismatch makes
Vitest load itself twice and every suite fails with `Cannot read properties of undefined (reading 'config')`).

## Structure

```
frontend/
├── index.html
├── vite.config.js        # Vue, Tailwind, proxy to the backend, Vitest
├── public/               # static assets (moon icon)
└── src/
    ├── main.js, App.vue, router.js   # routes; every page but /login needs a logged-in player
    ├── style.css         # Tailwind theme (night, moon, blood) and small utilities (btn, card, input)
    ├── api/              # fetch client (cookies, CSRF, dev login headers, problem+json errors), endpoints
    ├── auth/             # session (logged-in player), dev login of the tab
    ├── composables/      # polling, toasts
    ├── lib/              # pure logic: graph layout (force-directed), game rules shown by the UI
    ├── components/       # MapBoard (SVG map), PlayerList, PlayerToken, AppHeader, ToastList
    └── views/            # LoginView, LobbiesView, LobbyView, GameView
```

The maps have no coordinates: `lib/layout.js` places them with a deterministic force-directed layout
(linked places attract, all places repel), so a map always looks the same.
