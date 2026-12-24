# Contributing

Audience: developers · Describes: repository conventions, `.ai/tools/`, `.github/workflows/documentation.yml`, `.github/dependabot.yml`, `app/backend/pom.xml` (test setup), `app/frontend/package.json` (scripts), `app/agent/` · Checked against code: 2026-12-24

## How the code is organized

| Area | Components |
| :--- | :--- |
| Backend (`app/backend`) | Spring Boot 4.2, Java 25. Architecture tests enforce ports and adapters in three modules. |
| `pam` | Users, signups, roles, permissions and API keys |
| `competition` | Competitions, competitors, schools, archives and purge |
| `scoring` | Criteria, history, dashboards, checks and scoring agents |
| Shared `common` package | Security, health and error handling |
| Frontend (`app/frontend`) | Vue 3, TypeScript and Vite |
| Go agent (`app/agent`) | [Standalone](operations/scoring-agent.md) or [optional Compose agent profile](operations/deployment.md#server-built-in-agent) |
| PostgreSQL | Liquibase manages the schema. |

```mermaid
---
title: Backend modules and how permission checks cross them
---
graph TB
    subgraph Backend["🏗️ Spring Boot backend"]
        direction TB
        Backend_Spacer[" "]
        Competition["🏗️ «service»<br/>competition<br/>competitions, competitors, schools"]
        Scoring["🏗️ «service»<br/>scoring<br/>criteria, score history, dashboards"]
        Pam["🏗️ «service»<br/>pam<br/>users, signups, roles, permissions"]
        Common["🔧 «service»<br/>common<br/>security config, /health, errors<br/>used by every module"]
    end
    Database["🗄️ «database server»<br/>PostgreSQL 19"]

    %% Permission checks go through PAM
    Competition -->|"«uses» permission check"| Pam
    Scoring -->|"«uses» permission check"| Pam
    Pam -.->|"«depends on»"| Common
    %% Every module stores its data in the same database
    Backend -->|"«uses» JPA, one entity set per module"| Database

    classDef mod fill:#f8f9fa,stroke:#01579b,stroke-width:2px
    classDef shared fill:#f8f9fa,stroke:#8c7ae6,stroke-width:1px
    classDef db fill:#f8f9fa,stroke:#c92a2a,stroke-width:3px
    classDef group fill:none,stroke:#495057,stroke-width:1px
    classDef spacer fill:none,stroke:none,color:transparent

    class Competition,Scoring,Pam mod
    class Common shared
    class Database db
    class Backend group
    class Backend_Spacer spacer
```

See [AGENTS.md](../AGENTS.md) and `.ai/rules/` for area rules.

## Running it

Use the [Docker dev profile](operations/deployment.md#development). Open `http://localhost:3000/` for the app or `http://localhost:3000/swagger` for Swagger UI.

Use `/api/...` in browser requests. [nginx](operations/deployment.md#routing) removes `/api` before the backend routes `/v2/...`, `/login-user`, `/logout` and `/health`.

## Tests and checks

**Use a disposable, migrated PostgreSQL database for end-to-end tests.** Tests create their own data and roll it back. Purge tests commit and remove their data. They also remove **all** deleted competitions past the retention period.

Run backend checks in `app/backend`.

```bash
./mvnw test      # unit and architecture tests, no database needed
./mvnw verify    # also controller and end-to-end tests; the end-to-end tests need PostgreSQL
```

Run the frontend build in `app/frontend`.

```bash
npm run build    # type-check and production build; type errors fail it
```

Run Go checks in a container from `app/agent`.

```bash
docker run --rm -v "$PWD:/src" -w /src golang:1-bookworm go vet ./...
docker run --rm -u 1000:1000 -e GOCACHE=/tmp/gocache -v "$PWD:/src" -w /src golang:1-bookworm go test -race ./...
docker build -t arbitaja-agent .
```

Run tests as a non-root user. Root skips local-run tests. Install `pwsh` for Linux PowerShell tests. Use Windows for Windows PowerShell and cmd tests.

### Permission and role checks

1. Use Node.js 24 in `app/frontend`.
2. Start a disposable local stack with default roles, username `admin` and the example development HTTP cookie settings.
3. Export `ARBITAJA_TEST_URL` (for example, `http://localhost:3000`) and `ARBITAJA_TEST_ADMIN_PASSWORD` for that stack.
4. Run the tests below. They create users, roles, competitions and scores.
5. Discard the test database.

The first test compares the [permission table](admin/users-roles-permissions.md#permission-keys) with the API. Browser tests cover the suggested competition manager role, concurrent role changes, delayed responses and loss of restore access. They also cover organizer selection, role assignments, partial saves and deleted competitions.

```bash
node --test tests/permissionDocs.mjs
npm install --prefix tests --no-save --no-package-lock @playwright/test@1.66.1
./tests/node_modules/.bin/playwright install chromium
node tests/sessionRoles.mjs
node --test tests/competitionAdmin.mjs
```

## Updating dependencies

Each Monday, Dependabot examines Maven, npm, Go modules, GitHub Actions, Docker images and the Python documentation tools. It groups minor and patch updates for each ecosystem in PRs to `devel`. See [security updates](security.md#keeping-dependencies-up-to-date) for `main`.

Before a merge, compare each version with decisions 0021 and 0034.

- Use only long-term support (LTS) releases for Java and Node.js. Match the Temurin image and `java.version` in `pom.xml` by Java major version.
- Use stable nginx. For a new PostgreSQL major version, [dump and restore the data](operations/maintenance.md#moving-from-postgresql-17-to-19).
- After an image name or release line changes, review Docker `ignore` rules in [dependabot.yml](../.github/dependabot.yml). Use the [full repository name without the registry](https://docs.github.com/en/code-security/reference/supply-chain-security/dependabot-options-reference#ignore). For `docker.io/library/eclipse-temurin`, use `library/eclipse-temurin`. Current rules exclude Java 26 through 28 and permit Java 25 patches and Java 29. Update the ranges at the next LTS change.
- Keep TypeScript 5 until `openapi-typescript` and `vue-tsc` support a later major version. Only Docker has other exclusions.
- Backend images use the Maven wrapper. Review `app/backend/.mvn/wrapper/maven-wrapper.properties` for updates. To change versions, run `./mvnw wrapper:wrapper -Dmaven=<version>` in `app/backend`.

Run `./mvnw verify` with a test PostgreSQL database. Run `npm run build`. For image updates, also build the development and production Compose profiles.

## Changing the API

1. Change the backend controller or DTO. Keep DTO names stable.
2. Run `npm run generate:api` against a running backend to regenerate frontend TypeScript types.
3. Update `app/frontend/src/services/api.ts`.
4. For access without login, add the endpoint to [`app.public-apis`](security.md).

Keep [requests and responses](app/add_history.md) for `POST /v2/scoring/history` compatible with external scripts.

## Branches, commits and pull requests

- Use `feat/<issue>-<desc>`, `fix/<desc>` or `refactor/<desc>` for branches. Send PRs to **`devel`**. Reserve `main` for releases.
- Start a short commit summary with `feat:`, `fix:`, `refacto:`, `docs:` or `maintain:`. For large commits, list changes in the body.
- For changes visible to people or scripts, update [Unreleased](release-notes.md#unreleased) in the same PR. At release, give that section the tag name. Use it as the release description.
- Use the desired agent version as the GitHub release tag. Publication starts `.github/workflows/agent-release.yml`. It tests the agent and attaches [downloads](operations/scoring-agent.md#download) (`arbitaja-agent-linux-amd64`, `arbitaja-agent-windows-amd64.exe` and `SHA256SUMS`).

## Agent docs and symlinks

Claude Code uses `.claude/rules` and `.claude/skills` symlinks to `.ai/`. On Windows, enable Developer Mode or use an administrator shell. Before you clone the repository, run `git config --global core.symlinks true`. Without symlinks, Git writes text files and Claude Code loads no project rules.

## Documentation

Update documentation with the code. Put application behavior and operation in [docs/](README.md#writing-a-page). Update the `Checked against code` date. Keep development rules in `.ai/rules/` and reasons in `.ai/decisions/`.

### Find a section

For a lookup, run `python3 .ai/tools/section.py docs/troubleshooting.md` from the repository root. This lists the headings. Add a heading in quotes, for example `python3 .ai/tools/section.py docs/troubleshooting.md "API keys"`. The result includes the page header and all subsections. Check related sections for conditions and exceptions. Before any change, read the [required pages, rules, specs and decisions](../.ai/rules/documentation.md#before-a-change) in full.

### Token report

The [documentation workflow](../.github/workflows/documentation.yml) checks paths and section selection on documentation PRs. The job summary shows file sizes in `o200k_base` tokens. Actual context depends on the task. The budgets are advisory. Preserve required text above the limit.

| Scope | Tokens |
| :--- | ---: |
| `AGENTS.md` and `documentation.md` together | 1,500 |
| Each area rule | 3,000 |
| Each decision (also superseded decisions) | 750 |
| Documentation checks (`quality-check` and `markdown-standards` together) | 1,500 |

Run `python3 -B -m unittest discover -s .ai/tools` for the checks. For the report, use a Python 3.9 or later virtual environment. Run `python3 -m pip install -r .ai/tools/requirements.txt`. Run `python3 .ai/tools/tokens.py`. The first run downloads the encoding. The tool counts text locally.
