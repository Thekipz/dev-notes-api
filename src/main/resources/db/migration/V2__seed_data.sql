-- Pre-seeded teams and developers for local exploration & integration tests.
-- Demo password for all seeded accounts: password123
INSERT INTO teams (id, name) VALUES
    (1, 'platform'),
    (2, 'payments');

-- BCrypt(cost=10) hash of "password123"
INSERT INTO users (id, username, display_name, password_hash, team_id) VALUES
    (1, 'alice', 'Alice Chen', '$2a$10$YSc1RiHAJukLE3pjKA/40uUtB5LtsYTFuFYYr1p1EBokvL2TbacUy', 1),
    (2, 'bob',   'Bob Patel',  '$2a$10$YSc1RiHAJukLE3pjKA/40uUtB5LtsYTFuFYYr1p1EBokvL2TbacUy', 1),
    (3, 'carol', 'Carol Kim',  '$2a$10$YSc1RiHAJukLE3pjKA/40uUtB5LtsYTFuFYYr1p1EBokvL2TbacUy', 2),
    (4, 'dave',  'Dave Morales','$2a$10$YSc1RiHAJukLE3pjKA/40uUtB5LtsYTFuFYYr1p1EBokvL2TbacUy', 2);

INSERT INTO notes (id, title, content, visibility, owner_id, team_id, version) VALUES
    (1, 'Postgres Connection Pooling Runbook', '# PgBouncer Settings\n\nUse transaction pooling with `max_client_conn = 500`.', 'PUBLIC', 1, 1, 0),
    (2, 'Platform On-Call Escalation Notes', '## Primary Rotation\n\nCheck Grafana latency dashboard before paging.', 'TEAM', 1, 1, 0),
    (3, 'Alice Scratchpad: JVM GC Flags', 'Testing `-XX:+UseZGC` on staging worker pool.', 'PRIVATE', 1, 1, 0),
    (4, 'Payments Idempotency Keys Design', 'Store `Idempotency-Key` with 24h TTL in Postgres.', 'TEAM', 3, 2, 0);

INSERT INTO note_tags (note_id, tag) VALUES
    (1, 'postgres'),
    (1, 'runbook'),
    (2, 'oncall'),
    (2, 'platform'),
    (3, 'jvm'),
    (4, 'payments'),
    (4, 'architecture');

INSERT INTO note_revisions (id, note_id, revision_number, title, content, visibility, tags_snapshot, edited_by_id, change_summary) VALUES
    (1, 1, 1, 'Postgres Connection Pooling Runbook', '# PgBouncer Settings\n\nUse transaction pooling with `max_client_conn = 500`.', 'PUBLIC', 'postgres,runbook', 1, 'Initial seed revision'),
    (2, 2, 1, 'Platform On-Call Escalation Notes', '## Primary Rotation\n\nCheck Grafana latency dashboard before paging.', 'TEAM', 'oncall,platform', 1, 'Initial seed revision'),
    (3, 3, 1, 'Alice Scratchpad: JVM GC Flags', 'Testing `-XX:+UseZGC` on staging worker pool.', 'PRIVATE', 'jvm', 1, 'Initial seed revision'),
    (4, 4, 1, 'Payments Idempotency Keys Design', 'Store `Idempotency-Key` with 24h TTL in Postgres.', 'TEAM', 'architecture,payments', 3, 'Initial seed revision');

-- Advance identity sequences past explicit seed IDs (compatible with both H2 PostgreSQL mode and PostgreSQL)
ALTER TABLE teams ALTER COLUMN id RESTART WITH 100;
ALTER TABLE users ALTER COLUMN id RESTART WITH 100;
ALTER TABLE notes ALTER COLUMN id RESTART WITH 100;
ALTER TABLE note_revisions ALTER COLUMN id RESTART WITH 100;
