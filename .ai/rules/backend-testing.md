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

`build-helper-maven-plugin` adds four test roots. There is no `src/test/java`. Maven compiles them together. Only the file name suffix selects the test runner.

| Source set | Contents | Typical setup | Suffix → runner |
| :--- | :--- | :--- | :--- |
| `src/unitTest/java` | services, mappers, aspects, persistence adapters, domain models, security adapters and filters (`PamUserDetailsService`, `common/security/ApiKeyAuthenticationFilter`) | `@ExtendWith(MockitoExtension.class)`, `@Mock` ports. Servlet filters use `MockHttpServletRequest` / `MockFilterChain` | `*Test.java` → surefire (`mvn test`) |
| `src/architectureTest/java` | ArchUnit `HexagonalArchitectureTest` for each module, plus `CommonArchitectureTest` | plain JUnit + ArchUnit | `*Test.java` → surefire |
| `src/integrationTest/java` | controllers in isolation | Mockito + `MockMvcBuilders.standaloneSetup(...)` with mocked use cases, **no Spring context, no DB** | `*IT.java` → failsafe (`mvn verify`) |
| `src/e2eTest/java` | full-stack controller tests | `@SpringBootTest(classes = ArbitajaBackendApplication.class)`, `@AutoConfigureMockMvc`, `@Transactional`, module `*WebE2EBase` with `fixture` (`common/E2EFixture`) and autowired JPA repositories. **PostgreSQL is necessary.** | `*E2ETests.java` / `*E2EIT.java` → failsafe |

Use a suffix from the table. Maven skips other names, such as `*Tests.java` outside `e2eTest` that do not end in `*E2ETests.java`.

Unit, architecture and controller IT tests pass. Without PostgreSQL, expect only E2E failures.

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

Spring Boot 4 has separate test modules. The POM uses `spring-boot-starter-webmvc-test`, `-security-test` and `-data-jpa-test`. Import `@AutoConfigureMockMvc` from `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`.

For Jackson 3, import `ObjectMapper` and `JsonNode` from `tools.jackson.databind.*`. Do not use `com.fasterxml.jackson.databind`. For UTC, Jackson writes `OffsetDateTime` with `Z` (`2026-12-12T10:00:00Z`) in place of `+00:00`.

### E2E setup

**Use only a disposable PostgreSQL database.** The `*IT` command also selects `SchoolControllerV2E2EIT` because its name ends in `IT`. This test fails without a database.

- Failsafe sets `APP_ENVIRONMENT=test` in `pom.xml`. In an IDE, set it manually. This skips production startup checks. Without this setting, startup fails with `Unsafe setting APP_REMEMBER_ME_KEY`. Tests do not use the sample data that `test` adds.
- E2E tests use the data source in `application.yaml` (default `localhost:5432/arbitaja`, user `postgres`, password `admin`). Use `POSTGRES_*` environment variables for overrides. Liquibase creates and seeds the schema at startup.
- Compose service `db` does not publish port 5432 to the host. Run PostgreSQL locally or add a local port mapping.

For E2E tests that record scores, use `@WithMockUser(username = "admin")`.

1. Call `ScoringWebE2EBase.createPersonalApiKey(competitionLimit)`. It posts to `/v2/user/me/api-keys` as the current mock user.
2. Use `createCriterionLinkedToCompetition(competitionId, totalPoints)` for criteria through the API.
3. Send the key in `X-API-KEY` with the score.

For standalone MockMvc controller ITs, pass an `ApiKeyAuthenticationToken` with `.principal(...)`.

## E2E test data

Each test creates its own rows (spec 0022). Tests must pass on all migrated test databases regardless of other data or row order.

- Use the base class's `fixture` (`src/e2eTest/java/com/arbitaja/backend/common/E2EFixture`). `activeCompetition()` makes a competition active now with organizer `admin`, a new school and one enrolled competitor.
- Other helpers are `competition()`, `competition(name)`, `school()`, `competitor(schoolId, competitionId)`, `enrol(...)`, `adminId()` and `unique(prefix)`. Use `MISSING_ID` for an ID that no row has.
- Rely only on production seeds (user `admin`, system and competition roles and permissions). Do not find sample rows by name (`Noor meister`, `RandomSchool`, `competitor`, `noRolesTestUser`).
- Do not select "the first" row (`findAll().stream().findFirst()` or a query without `ORDER BY`). Do not count all rows. Do not delete rows visible to other tests (`deleteAll()`).
- For a user without permissions, call `fixture.noRolesUser()`. Use `E2EFixture.NO_ROLES_USER` with `@WithMockUser(username = E2EFixture.NO_ROLES_USER)` or `.with(user(...))`.
- Find list results by the test's own name with `search`. Do not rely on the first unfiltered page.

### Transactions

`@Transactional` tests roll back. `JdbcTemplate` joins the test transaction through the same `DataSource`. Do not commit test data. Do not use `@Commit` or `REQUIRES_NEW`. Row counts stay the same.

Only purge tests have an exception (`CompetitionLifecycleE2ETests`, `ScoringAgentE2ETests.thePurgeRemoves…`, spec 0041, `decisions/0042.*`). Each competition purge uses `REQUIRES_NEW` and cannot see uncommitted rows.

- Use `@Transactional(propagation = Propagation.NOT_SUPPORTED)`. Commit all test data, also from `setUp`.
- Record test data in `common/CommittedPurgeData`. In a `finally` block, call its `cleanUp()`. It purges the competitions again and removes residual schools, criteria and audit events.
- Use IDs from the test rows. Fixed IDs can conflict with committed rows from other runs.

### Extra data

Before `./mvnw verify`, run `src/e2eTest/sql/extra-data.sql` only on a disposable test database. Do not use production. Use the `psql` command in the file header. The script commits extra schools, competitions (one finished), competitors, criteria and scoring history. It moves seed rows to the end of each table to test independence from other data and row order. Maven does not run this script because it is outside the classpath.

## Coverage and mutation testing

- JaCoCo runs on each build. `verify` writes `target/site/jacoco-global`.
- The Maven profile `mutation-testing` runs PIT for `com.arbitaja.backend.*` without E2E tests. It also runs dependency analysis. Use `./mvnw -Pmutation-testing test-compile org.pitest:pitest-maven:mutationCoverage`.

## CI

No CI workflow runs backend or frontend tests. Only on release publication, `.github/workflows/agent-release.yml` runs the agent's `go vet` and `go test` before the binary builds.
