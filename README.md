# lgw — Loup Garou World

A revisited Werewolf game, playable online: a map on which players move around, with more mechanics to come.

## Architecture

```
┌────────────┐   REST    ┌────────────┐  local socket  ┌────────────┐
│  frontend  │ ────────► │  backend   │ ─────────────► │    core    │
│ Vue + Vite │           │   Spring   │                │    Java    │
│  Tailwind  │           │            │                │  (rules)   │
└────────────┘           └─────┬──────┘                └────────────┘
                               │
                         ┌─────▼──────┐
                         │ PostgreSQL │
                         └────────────┘
```

| Folder                     | Subproject  | Stack                     |
|----------------------------|-------------|---------------------------|
| [`core/`](core/)           | Game logic engine | Java                |
| [`backend/`](backend/)     | API         | Java, Spring Boot         |
| [`frontend/`](frontend/)   | Web client  | Vue 3, Vite, Tailwind CSS |
| [`docs/`](docs/)           | Contracts between subprojects, architecture | — |

Everything runs on Docker (`docker-compose.yml`).

## Getting started

Requirement: Docker (Docker Desktop on Windows / macOS). Nothing else: each image builds its
subproject itself (Maven, npm).

```bash
cp .env.example .env                     # ports, backend profile
cp backend/.env.example backend/.env     # Discord credentials (DISCORD_CLIENT_ID, DISCORD_CLIENT_SECRET)
docker compose up --build -d             # core, then backend, then frontend
```

Then open http://localhost:5173. Each service starts once the previous one is healthy
(`docker compose ps` shows it). In the Discord developer portal (OAuth2 → Redirects), the redirect URI
is `http://localhost:5173/login/oauth2/code/discord`.

Without Discord: `SPRING_PROFILES_ACTIVE=dev` in `.env`, then log in with any player name (one browser
tab per player).

```bash
docker compose logs -f backend           # logs of a service
docker compose down                      # stop everything
```

The games are in the backend's memory: restarting the backend (or `down`) forgets them.

## Deploy on a server (Ubuntu)

A domain whose DNS `A` record points to the server, Docker (Engine + compose plugin) on it, and at
least 2 GB of RAM (the images build with Maven and npm; add swap below 4 GB).

```bash
git clone https://github.com/tgv21/lgw.git && cd lgw
cp .env.example .env                     # FRONTEND_URL=https://lgw.example.com, SPRING_PROFILES_ACTIVE empty
cp backend/.env.example backend/.env     # Discord credentials
docker compose up --build -d
```

The ports only listen on `127.0.0.1`: an HTTPS reverse proxy is the way in. With Caddy (certificate
from Let's Encrypt, renewed by itself), `/etc/caddy/Caddyfile`:

```
lgw.example.com {
    reverse_proxy 127.0.0.1:5173
}
```

The proxy's `X-Forwarded-Proto: https` goes through the frontend's nginx to the backend, which then
builds `https://` Discord redirect URIs: in the Discord developer portal, add
`https://lgw.example.com/login/oauth2/code/discord`. Never run a server with `SPRING_PROFILES_ACTIVE=dev`
(no security). Update with `git pull && docker compose up --build -d`: this ends the games in progress.

To update without ending them (the lobbies and games in progress stay on the old version, the new ones
start on the new version), deploy with `deploy/lgw.sh` instead: see [deploy/README.md](deploy/README.md).

## Contributing

The repo follows **git flow**, and each branch targets **a single** subproject.
See [CONTRIBUTING.md](CONTRIBUTING.md).
