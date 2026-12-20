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

## Contributing

The repo follows **git flow**, and each branch targets **a single** subproject.
See [CONTRIBUTING.md](CONTRIBUTING.md).
