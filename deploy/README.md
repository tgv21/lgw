# Deploying without downtime

The lobbies and games live in the memory of the backend and the core, so restarting them ends every game in
progress. `deploy/lgw.sh` runs each version next to the previous ones instead:

- the lobbies and games **already open stay on the version that created them**, until they end;
- the lobby list and **every new lobby are on the newest version** (the *current* one);
- an old version is stopped once it holds nothing any more (or after `LGW_DRAIN_MAX`, 6 h by default).

```
                    ┌─> lgw-v20261223100000 (core, backend, frontend)  ← lobbies and games v20261223100000-…
Caddy ─> lgw-edge ──┤
  (HTTPS)  (nginx)  └─> lgw-v20261223160000 (core, backend, frontend)  ← everything else: list, new lobbies
                              │
                         lgw-infra db (PostgreSQL: sessions, shared by every version)
```

## How it works

- **Ids carry the version.** A backend started with `LGW_VERSION=v20261223160000` names its lobbies and games
  `v20261223160000-<uuid>`. A game keeps the version of its lobby, since the same backend creates it.
- **The edge routes by id.** `lgw-edge` (nginx, on `FRONTEND_PORT`) reads the version in
  `/lobbies/<id>`, `/games/<id>`, `/api/lobbies/<id>/…` and `/api/games/<id>/…`, and sends the request to the
  frontend of that version, whose nginx forwards `/api` to its own backend. Everything else goes to the current
  version. So a player who reloads the page of an old game gets the old frontend too. The built files
  (`/assets/…`) are asked to the current version first, then to the older ones.
- **Reloads are graceful.** The edge configuration (`deploy/.state/edge/default.conf`) is rewritten and reloaded
  (`nginx -s reload`): the open connections (live updates) are not cut.
- **Logins are shared.** The sessions are in PostgreSQL, which every version uses: a player stays logged in
  whichever version answers.
- **`GET /actuator/activity`** on a backend tells how many lobbies and running games it holds. The script reads
  it from inside the container: it is not reachable from outside.

## Commands

| Command | What it does |
|---|---|
| `deploy/lgw.sh deploy [version]` | Builds and starts a new version (default name: `v` + UTC date and time). Once it is healthy, it becomes the current version. If it fails, the current version stays. |
| `deploy/lgw.sh status` | Lists the running versions, with their lobbies and games, and how long each old one has been draining. |
| `deploy/lgw.sh reap` | Stops the old versions that hold nothing, or that have drained for longer than `LGW_DRAIN_MAX`. `deploy` also runs it. |
| `deploy/lgw.sh promote <version>` | Rollback: makes a version that is still running the current one again. |
| `deploy/lgw.sh stop <version>` | Stops an old version now, even if games are running on it. |
| `deploy/lgw.sh logs <version> [service]` | Follows the logs of a version (`core`, `backend`, `frontend`). |

`LGW_DRAIN_MAX` (seconds, default `21600`) can be set in the `.env` of the repository.

## Setup on the server (once)

Coming from `docker compose up` (project `lgw`). The db keeps its volume `lgw_db-data`, so nobody has to log in
again. The edge takes over port `FRONTEND_PORT`, so the Caddyfile does not change.

```bash
cd ~/lgw && git pull
chmod +x deploy/lgw.sh
docker compose down                 # the last time with downtime: the old stack frees the port and the volume
deploy/lgw.sh deploy
```

Stop old versions automatically, every 5 minutes (`crontab -e`):

```
*/5 * * * * /home/<user>/lgw/deploy/lgw.sh reap >> /home/<user>/lgw/deploy/.state/reap.log 2>&1
```

After that, every update is `git pull && deploy/lgw.sh deploy`.

## Rules for versions that run side by side

- **Database**: two versions use it at the same time. A migration must keep working with the previous version:
  add tables and columns, rename or drop them in a later deployment.
- **API**: a player whose tab was open before the deployment keeps the old frontend's code loaded. If they then
  open the lobby list or create a lobby, that code calls the new backend. Keep the API compatible from one version
  to the next, or ask players to reload.
- **Sessions**: they are stored serialized. A Spring Security upgrade can make an old session unreadable, and
  the player then logs in again.
- **Memory**: while a version drains, two backends and two cores run. Count about 1 GB per version.
- **Old lobbies are not in the list.** The list comes from the current version: an old lobby that is still
  waiting can only be joined through its link.
- **The `lgw` project of `docker-compose.yml`** (local development) must not run on the server together with
  this setup: it uses the same volume and the same port. The script refuses to start while it runs.
