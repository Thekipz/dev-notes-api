## Interview Q&A

The questions that I took time on were primarily scope- and requirements-related—for example, whether we wanted authentication, history, concurrent editing, and collaboration. For these, I decided to keep it simple for exercise purposes and include only a basic history and pre-created authenticated profiles, with no real-time concurrent editing since stateful co-editing would violate stateless REST principles (relying on `ETag`/`If-Match` optimistic locking instead).

I took some time deciding on soft-delete and restore functionality since it adds storage usage and minor complexity by requiring queries to filter out deleted rows (`deleted_at IS NULL`). I chose to proceed even though it currently uses an in-memory DB, with the thought that in a real implementation storage would be external and I find a lot of value in the feature.

The only real architectural design choice here was the storage mechanism, and SQL was clearly the best fit due to the structured relationships between a note, user, team, and revision, as well as the need to maintain ACID-compliant changes during edits. In addition, I was already familiar with the H2 in-memory DB, which supports PostgreSQL compatibility mode. The language and framework were chosen due to familiarity.

Since this was quickly built using Antigravity agents, I did not feel constrained by time, but if this were actually going to be delivered, I would implement a more robust OAuth setup and likely add features such as an indicator when a note is currently being edited. At larger scale, I would also add a caching layer. Because this is an exercise, I omitted those features for brevity.

<br>
<br>

---

<br>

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
