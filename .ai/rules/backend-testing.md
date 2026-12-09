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
| `src/e2eTest/java` | full-stack controller tests | `@SpringBootTest(classes = ArbitajaBackendApplication.class)`, `@AutoConfigureMockMvc`, `@Transactional`, module `*WebE2EBase` with autowired JPA repositories; **needs PostgreSQL** | `*E2ETests.java` / `*E2EIT.java` → failsafe |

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
```

E2E tests need `APP_ENVIRONMENT=test` (sample data, no production startup checks); the failsafe plugin sets it in `pom.xml`, so set it yourself when running them from an IDE. Without it the context fails with `Unsafe setting APP_REMEMBER_ME_KEY`. E2E tests connect to the datasource from `application.yaml` (default `localhost:5432/arbitaja`, user `postgres`, password `admin`; override with `POSTGRES_*` env vars). Liquibase creates and seeds the schema when the context starts. Because the tests are `@Transactional`, their changes are rolled back, but some `@BeforeEach` methods `deleteAll()` scoring history. Don't point them at a database whose data you need. The compose `db` service does not publish port 5432 to the host, so either run Postgres yourself or add a port mapping locally. (`SchoolControllerV2E2EIT` ends in `IT`, so the `*IT` run above also picks it up and fails without a DB.)

E2E tests that record scores create a personal key with `ScoringWebE2EBase.createPersonalApiKey(competitionLimit)` (it posts to `/v2/user/me/api-keys` as the current mock user, so call it inside a `@WithMockUser(username = "admin")` test) and send it as the `X-API-KEY` header. Controller ITs (standalone MockMvc) pass an `ApiKeyAuthenticationToken` with `.principal(...)` instead.

## Coverage and mutation testing

- JaCoCo runs on every build. `verify` writes `target/site/jacoco-global`.
- The `mutation-testing` Maven profile adds PIT mutation testing for `com.arbitaja.backend.*`, excluding the E2E tests: `./mvnw -Pmutation-testing test-compile org.pitest:pitest-maven:mutationCoverage`. It also runs dependency analysis.

## CI

No CI workflow runs tests.
