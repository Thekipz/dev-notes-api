# Architecture & Design Tradeoffs

## 1. Storage: H2 (PostgreSQL Mode) -> PostgreSQL vs. NoSQL

**Decision:** Spring Data JPA + Flyway on in-memory H2 configured with `MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH`, paired with an `application-postgres.yml` profile for drop-in PostgreSQL deployment.

**Why PostgreSQL over NoSQL:**
- The domain has clear relational boundaries: `teams`, `users`, `notes`, `note_tags`, and `note_revisions`.
- Cross-team visibility filtering, tag joins, soft-delete filtering (`deleted_at IS NULL`), and atomic note-update + revision-insert transactions benefit directly from ACID guarantees and relational indexing.
- If semi-structured developer metadata (e.g., code language hints or custom frontmatter) or full-text search is added later, PostgreSQL natively supports `JSONB` and `tsvector` without introducing a second database.
- H2 does not emulate NoSQL engines; targeting PostgreSQL keeps the in-memory layer faithful to production SQL semantics.

**Migration to PostgreSQL:**
1. Add `org.postgresql:postgresql` and `org.flywaydb:flyway-database-postgresql` to `pom.xml`.
2. Start with `--spring.profiles.active=postgres` and supply `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `APP_JWT_SECRET`.

---

## 2. Concurrency: Optimistic Locking (`ETag` / `If-Match`) vs. Real-Time CRDTs

**Decision:** Stateless REST optimistic locking backed by JPA `@Version`, exposed as HTTP `ETag` and enforced via `If-Match`.

- Missing `If-Match` on `PUT /api/notes/{id}` or `POST /api/notes/{id}/revisions/{rev}/restore` -> `428 Precondition Required`.
- Optional `If-Match` on `DELETE /api/notes/{id}`: omitted header skips version check; if provided, must match current strong `ETag` (blank, weak `W/`, unparseable, or stale -> `412 Precondition Failed`).
- Stale, weak (`W/"..."`), unparseable `If-Match`, or concurrent JPA commit collision -> `412 Precondition Failed`.

**Tradeoff vs. Google Docs-style co-editing:**
- True multi-cursor editing requires stateful WebSockets/SSE, OT/CRDT merge algorithms (e.g., Yjs/Automerge), presence tracking, and pub-sub fanout—a major architectural shift away from a stateless REST API.
- Optimistic locking prevents silent lost updates across teammates editing the same `TEAM` note while keeping every request stateless and horizontally scalable.

---

## 3. Revision History & Soft Delete

- **Append-only `note_revisions`:** Every create, update, and revision restore writes an immutable snapshot (`title`, `content`, `visibility`, sorted `tags_snapshot`, `edited_by_id`, `change_summary`) inside the same transaction as the note mutation.
- **Restore as a new version:** Restoring revision `N` does not erase history; it writes revision `latest + 1` and requires `If-Match` so restores are also concurrency-safe.
- **Soft delete (`deleted_at`):** `DELETE /api/notes/{id}` marks `deleted_at` instead of dropping rows, preserving audit history and allowing owner-only recovery via `POST /api/notes/{id}/undelete`. Every read and search query filters `deleted_at IS NULL`.

---

## 4. Authentication & Cross-Team Privacy

**Decision:** Stateless HS256 JWT authentication using Spring Security's OAuth2 Resource Server (`NimbusJwtEncoder` / `NimbusJwtDecoder`) with Flyway-seeded users and teams (`V2__seed_data.sql`).

| Visibility | Read | Edit / Restore Revision | Change Visibility / Delete | Undelete |
| :--- | :--- | :--- | :--- | :--- |
| `PRIVATE` | Owner only (`404` for others) | Owner only | Owner only | Owner only (`404` for others) |
| `TEAM` | Same team (`404` for other teams) | Same team | Owner only (`403` for teammates) | Owner only (`404` for non-owners) |
| `PUBLIC` | All authenticated users | Owner's team (`403` for other teams) | Owner only (`403` for non-owners) | Owner only (`404` for non-owners) |

**Security invariant:** Unreadable notes (and `POST /undelete` calls by any non-owner, including teammates on `TEAM` notes and non-owners on `PUBLIC` notes) return `404 Not Found` rather than `403 Forbidden` to prevent leaking private, cross-team, or deleted note IDs. Only the owner may alter a note's `visibility`, preventing a teammate from flipping a `TEAM` note to `PRIVATE` and locking out its creator.

**Deferred for production:** OIDC/SSO integration, refresh/revocation tokens, per-note cross-team ACL shares (`note_shares`), and user/team administration endpoints.
