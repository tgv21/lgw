# Contributing to lgw

## Git flow

| Branch           | Purpose                                       |
|------------------|-----------------------------------------------|
| `main`           | Production. Only receives releases / hotfixes |
| `develop`        | Integration. Base for every feature           |
| `feature/...`    | New feature, branched from `develop`          |
| `bugfix/...`     | Fix on `develop`                              |
| `release/x.y.z`  | Release preparation                           |
| `hotfix/x.y.z`   | Urgent fix on `main`                          |

Version tags: `vX.Y.Z`.

## Golden rule: one branch = one subproject

Each `feature/` or `bugfix/` branch touches **a single** scope:

| Scope    | Branch prefix            | Allowed folders                              |
|----------|--------------------------|----------------------------------------------|
| Core     | `feature/core/<name>`     | `core/`                                     |
| Backend  | `feature/backend/<name>`  | `backend/`                                  |
| Frontend | `feature/frontend/<name>` | `frontend/`                                 |
| Infra    | `feature/infra/<name>`    | repo root (`docker-compose.yml`, `docs/`, hooks…) |

If a feature requires changes in several subprojects, split it into several branches
(e.g. `feature/core/night-vote` then `feature/backend/night-vote`).

Contracts between subprojects (core↔backend socket protocol, backend↔frontend REST API)
are documented in `docs/`.

### Example

```bash
git flow feature start core/night-vote
# ... work in core/ only ...
git flow feature finish core/night-vote
```

## Scope-check hook

A `pre-commit` hook rejects out-of-scope commits. Enable it once after cloning:

```bash
git config core.hooksPath .githooks
git flow init -d   # if git-flow is not initialized locally yet
```

## Commit messages

Recommended format: `<type>(<scope>): <description>`

Types: `feat`, `fix`, `refactor`, `test`, `docs`, `chore`.
Example: `feat(core): add night vote resolution`
