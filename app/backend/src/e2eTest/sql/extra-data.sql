-- Spec 0022: commits extra data to the E2E test database, to check that the E2E tests pass
-- against a database that holds more than the Liquibase seed data, in any row order.
--
-- Not on the test classpath and never run by Maven. Only for a throwaway test database, never
-- production. Run it by hand after Liquibase has migrated the database, then run `./mvnw verify`.
-- It can run any number of times: each run adds new rows with new names.
--
--   psql -h localhost -U postgres -d arbitaja -v ON_ERROR_STOP=1 -f src/e2eTest/sql/extra-data.sql
--
-- What it adds: two schools, an active and an inactive competition, two competitors enrolled in
-- both, two criteria linked to both, and scoring history in both. It also rewrites every existing
-- school, competition and competitor row in place, which moves those rows to the end of their
-- tables, so a query without ORDER BY no longer returns the seed rows first.

BEGIN;

CREATE TEMP TABLE extra_run ON COMMIT DROP AS
SELECT to_char(clock_timestamp(), 'YYYYMMDDHH24MISSUS') AS suffix,
       (SELECT id FROM "user" WHERE username = 'admin') AS admin_id;

UPDATE school SET name = name;
UPDATE competition SET name = name;
UPDATE competitor SET alias = alias;

CREATE TEMP TABLE extra_school ON COMMIT DROP AS
WITH inserted AS (
    INSERT INTO school (name, created_at)
    SELECT 'Extra school ' || n || ' ' || suffix, now() FROM extra_run, generate_series(1, 2) n
    RETURNING id
)
SELECT id, row_number() OVER (ORDER BY id) AS n FROM inserted;

CREATE TEMP TABLE extra_competition ON COMMIT DROP AS
WITH inserted AS (
    INSERT INTO competition (name, organizer_id, start_time, end_time, score_showtime, publish_scores)
    SELECT 'Extra active ' || suffix, admin_id,
           now() - interval '2 hours', now() + interval '2 days', now() + interval '1 day', true
    FROM extra_run
    UNION ALL
    SELECT 'Extra finished ' || suffix, admin_id,
           now() - interval '30 days', now() - interval '29 days', now() - interval '29 days', true
    FROM extra_run
    RETURNING id
)
SELECT id FROM inserted;

CREATE TEMP TABLE extra_competitor ON COMMIT DROP AS
WITH personal AS (
    INSERT INTO personal_data (full_name, email, school_id, created_at)
    SELECT 'Extra competitor ' || s.n, 'extra-' || s.n || '-' || suffix || '@extra.invalid', s.id, now()
    FROM extra_school s, extra_run
    RETURNING id, full_name
), inserted AS (
    INSERT INTO competitor (public_display_name_type, alias, personal_data_id)
    SELECT 1, 'extra_' || p.id || '_' || suffix, p.id FROM personal p, extra_run
    RETURNING id
)
SELECT id FROM inserted;

INSERT INTO competitor_competition (competitor_id, competition_id)
SELECT c.id, k.id FROM extra_competitor c, extra_competition k;

CREATE TEMP TABLE extra_criterion ON COMMIT DROP AS
WITH inserted AS (
    INSERT INTO scoring_criteria (name, description, is_manual, total_points, is_generalized,
                                  expected_result, is_template, visibility_level)
    SELECT 'Extra criterion ' || n || ' ' || suffix, 'extra', true, 50, false, 'extra', false, 0
    FROM extra_run, generate_series(1, 2) n
    RETURNING id
)
SELECT id FROM inserted;

INSERT INTO competition_scoring_criteria (competition_id, criteria_id)
SELECT k.id, c.id FROM extra_competition k, extra_criterion c;

INSERT INTO scoring_history (competitor_id, competition_id, scoring_criteria_id, points_given, result,
                             created_at, added_by_user_id)
SELECT p.id, k.id, c.id, 10, 'extra', now() - interval '1 hour', r.admin_id
FROM extra_competitor p, extra_competition k, extra_criterion c, extra_run r;

COMMIT;
