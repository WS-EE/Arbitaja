---
paths:
  - "app/backend/src/unitTest/**"
  - "app/backend/src/integrationTest/**"
  - "app/backend/src/e2eTest/**"
  - "app/backend/src/architectureTest/**"
  - "app/backend/pom.xml"
---

# Backend testing and coverage

## Test source sets

`build-helper-maven-plugin` adds four test roots (there is no `src/test/java`). They are all compiled together, and which Maven plugin runs a test depends **only on its file-name suffix**:

| Source set | What's in it | Typical setup | Suffix → runner |
| :--- | :--- | :--- | :--- |
| `src/unitTest/java` | services, mappers, aspects, persistence adapters, domain models, security adapters and filters (`PamUserDetailsService`, `common/security/ApiKeyAuthenticationFilter`) | `@ExtendWith(MockitoExtension.class)`, `@Mock` ports; servlet filters use `MockHttpServletRequest` / `MockFilterChain` | `*Test.java` → surefire (`mvn test`) |
| `src/architectureTest/java` | ArchUnit `HexagonalArchitectureTest` per module, plus `CommonArchitectureTest` | plain JUnit + ArchUnit | `*Test.java` → surefire |
| `src/integrationTest/java` | controllers in isolation | Mockito + `MockMvcBuilders.standaloneSetup(...)` with mocked use cases, **no Spring context, no DB** | `*IT.java` → failsafe (`mvn verify`) |
| `src/e2eTest/java` | full-stack controller tests | `@SpringBootTest(classes = ArbitajaBackendApplication.class)`, `@AutoConfigureMockMvc`, `@Transactional`, module `*WebE2EBase` with `fixture` (`common/E2EFixture`) and autowired JPA repositories; **needs PostgreSQL** | `*E2ETests.java` / `*E2EIT.java` → failsafe |

A test whose name ends in anything else (for example `*Tests.java` outside `e2eTest`) is never run. Name new tests with one of the suffixes in the table.

All unit, architecture and controller IT tests pass. The only expected failures are the E2E tests when no PostgreSQL is reachable.

## Commands (from `app/backend`)

```bash
./mvnw test                                   # all *Test.java: unit + architecture
./mvnw test -Dtest=ManageCompetitionServiceTest
./mvnw test -Dtest='*HexagonalArchitectureTest'
./mvnw verify                                 # + failsafe (*IT, *E2ETests) + JaCoCo report
./mvnw verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ScoringHistoryControllerV2IT   # one failsafe test
./mvnw test-compile failsafe:integration-test -Dit.test='*IT'                                              # only the controller ITs
./mvnw package -DskipITs                       # build without failsafe; since failsafe 3.6 -DskipTests no longer skips it
```

Spring Boot 4 split the test support into modules: the pom pulls `spring-boot-starter-webmvc-test`, `-security-test` and `-data-jpa-test`. `@AutoConfigureMockMvc` is `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`, and Jackson is version 3, so tests import `tools.jackson.databind.*` (`ObjectMapper`, `JsonNode`), not `com.fasterxml.jackson.databind`. Jackson 3 writes `OffsetDateTime` values with `Z` for UTC (`2026-12-12T10:00:00Z`), not `+00:00`.

E2E tests need `APP_ENVIRONMENT=test` (no production startup checks); the failsafe plugin sets it in `pom.xml`, so set it yourself when running them from an IDE. Without it the context fails with `Unsafe setting APP_REMEMBER_ME_KEY`. The tests don't use the sample data `test` adds. E2E tests connect to the datasource from `application.yaml` (default `localhost:5432/arbitaja`, user `postgres`, password `admin`; override with `POSTGRES_*` env vars). Liquibase creates and seeds the schema when the context starts. Use a test database, never one whose data you need. The compose `db` service does not publish port 5432 to the host, so either run Postgres yourself or add a port mapping locally. (`SchoolControllerV2E2EIT` ends in `IT`, so the `*IT` run above also picks it up and fails without a DB.)

E2E tests that record scores create a personal key with `ScoringWebE2EBase.createPersonalApiKey(competitionLimit)` (it posts to `/v2/user/me/api-keys` as the current mock user, so call it inside a `@WithMockUser(username = "admin")` test) and send it as the `X-API-KEY` header. Criteria come from `createCriterionLinkedToCompetition(competitionId, totalPoints)`, through the API. Controller ITs (standalone MockMvc) pass an `ApiKeyAuthenticationToken` with `.principal(...)` instead.

## E2E test data

Every E2E test makes the rows it uses, so the suite passes against any migrated database, whatever else it holds and in any row order (spec 0022):

- Use the base class's `fixture` (`src/e2eTest/java/com/arbitaja/backend/common/E2EFixture`): `activeCompetition()` (a competition active now, organized by `admin`, with a new school and one competitor enrolled), `competition()` / `competition(name)`, `school()`, `competitor(schoolId, competitionId)`, `enrol(...)`, `adminId()`, `unique(prefix)`, and `MISSING_ID` for an id no row has.
- Never take "the first" row of a table (`findAll().stream().findFirst()`, a query without `ORDER BY`), never count all rows of a table, never look up sample rows by name (`Noor meister`, `RandomSchool`, `competitor`, `noRolesTestUser`), and never delete rows other tests may see (`deleteAll()`). The only seeded rows a test may rely on are the `admin` user, the system and competition roles, and the permissions, because production has them too.
- For a user without permissions, call `fixture.noRolesUser()` in the test and use `E2EFixture.NO_ROLES_USER` as the username (`@WithMockUser(username = E2EFixture.NO_ROLES_USER)` or `.with(user(...))`).
- Look up a list result by the test's own name with `search`, not on the first page of everything.
- Test data is never committed: the tests are `@Transactional` and roll back, and `JdbcTemplate` joins the test transaction because it uses the same `DataSource`. No `@Commit`, no `REQUIRES_NEW`. A run leaves the row counts as they were.
- The one exception is the tests that run the purge (`CompetitionLifecycleE2ETests`, `ScoringAgentE2ETests.thePurgeRemoves…`): the purge runs each competition in a `REQUIRES_NEW` transaction, which can't see uncommitted rows, so these methods are `@Transactional(propagation = Propagation.NOT_SUPPORTED)` and commit their data, `setUp`'s included (spec 0041, `decisions/0042.*`). They name what they make in `common/CommittedPurgeData` and call its `cleanUp()` in a `finally` block: it purges the competitions again, then deletes the schools, criteria and audit events left. Committed rows can collide with a later run's, so use ids from the test's own rows, never fixed ones.
- `src/e2eTest/sql/extra-data.sql` commits extra schools, competitions (one finished), competitors, criteria and scoring history, and moves the seed rows to the end of their tables. Run it on a throwaway test database (never production) before `./mvnw verify` to check that the tests still pass with other data; the header of the file shows the `psql` command. It isn't on the classpath, so Maven never runs it.

## Coverage and mutation testing

- JaCoCo runs on every build. `verify` writes `target/site/jacoco-global`.
- The `mutation-testing` Maven profile adds PIT mutation testing for `com.arbitaja.backend.*`, excluding the E2E tests: `./mvnw -Pmutation-testing test-compile org.pitest:pitest-maven:mutationCoverage`. It also runs dependency analysis.

## CI

No CI workflow runs the backend or frontend tests. `.github/workflows/agent-release.yml` runs the agent's `go vet` and `go test` only when a release is published, before building its binaries.
