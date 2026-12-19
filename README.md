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

```bash
cp .env.example .env
docker compose up -d
```

## Contributing

The repo follows **git flow**, and each branch targets **a single** subproject.
See [CONTRIBUTING.md](CONTRIBUTING.md).
