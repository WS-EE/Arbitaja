# End-to-end tests

Full-stack controller tests (MockMvc and the Spring context) for the `pam`, `competition` and `scoring` modules, run against PostgreSQL by `./mvnw verify`.

Each test makes its own data with `common/E2EFixture` and rolls it back, so the suite passes against any migrated test database. `sql/extra-data.sql` adds unrelated data to check that. How to write and run these tests is in `.ai/rules/backend-testing.md`.
