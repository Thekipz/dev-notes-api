# Developer Notes REST API (`dev-notes-api`)

Java Spring Boot REST API for developer note-taking with an in-memory H2 backend (PostgreSQL compatibility mode), Flyway migrations, stateless JWT auth, cross-team visibility rules, `ETag`/`If-Match` optimistic locking, soft delete, and append-only revision history.

See [DESIGN.md](DESIGN.md) for architecture decisions and tradeoffs.

## Quick Start

```powershell
# Run tests
.\mvnw.cmd test

# Start the server (http://localhost:8080)
.\mvnw.cmd spring-boot:run
```

- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:8080/v3/api-docs`
- **H2 Console:** `http://localhost:8080/h2-console` (`JDBC URL: jdbc:h2:mem:devnotes`, user `sa`, empty password)

## Pre-Seeded Accounts

Password for all seeded accounts: `password123`

| Username | Display Name | Team |
| :--- | :--- | :--- |
| `alice` | Alice Chen | `platform` |
| `bob` | Bob Patel | `platform` |
| `carol` | Carol Kim | `payments` |
| `dave` | Dave Morales | `payments` |

## Endpoints

- `POST /api/auth/login` — Exchange credentials for a Bearer JWT
- `GET /api/auth/me` — Current authenticated user profile
- `POST /api/notes` — Create a Markdown note (returns `201` + `ETag`)
- `GET /api/notes?q=&tag=&visibility=&page=&size=&sort=` — Paginated visibility-scoped search
- `GET /api/notes/{id}` — Fetch note + `ETag`
- `PUT /api/notes/{id}` — Update note (requires `If-Match: "<version>"`)
- `DELETE /api/notes/{id}` — Owner-only soft delete (optional `If-Match`)
- `POST /api/notes/{id}/undelete` — Owner-only restore of a soft-deleted note
- `GET /api/notes/{id}/revisions` — Paginated revision history
- `GET /api/notes/{id}/revisions/{revisionNumber}` — Single revision snapshot
- `POST /api/notes/{id}/revisions/{revisionNumber}/restore` — Restore revision as new version (requires `If-Match`)

## VS Code Workspace

Open `dev-notes-api.code-workspace` in VS Code to load build/test tasks and the Spring Boot launch configuration.
