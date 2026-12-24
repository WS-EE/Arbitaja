# Contributing

Audience: developers · Describes: repository conventions, `.github/dependabot.yml`, `app/backend/pom.xml` (test setup), `app/frontend/package.json` (scripts), `app/agent/` · Checked against code: 2026-12-24

## How the code is organised

- **Backend:** Spring Boot 4.2 on Java 25, in `app/backend`. It is split into three modules built as ports and adapters (hexagonal):
  - `pam`: users, signups, roles, permissions and API keys
  - `competition`: competitions, competitors and schools, archiving and the purge
  - `scoring`: criteria, score history, dashboards, checks and scoring agents

  A shared `common` package holds security, health and error handling. Architecture tests enforce the layering.
- **Frontend:** Vue 3, TypeScript and Vite, in `app/frontend`.
- **Scoring agent.** The Go binary in `app/agent` runs [standalone](operations/scoring-agent.md) or with the [optional Compose agent profile](operations/deployment.md#server-built-in-agent).
- **Database:** PostgreSQL. The schema is managed by Liquibase.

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

The detailed rules for each area are in [`AGENTS.md`](../AGENTS.md) and `.ai/rules/`. They are written for coding agents but are just as useful for people.

## Running it

See [operations/deployment.md](operations/deployment.md). The usual setup is the `dev` Docker profile at `http://localhost:3000/`, with Swagger UI at `http://localhost:3000/swagger`.

## Tests and checks

Backend (from `app/backend`):

```bash
./mvnw test      # unit and architecture tests, no database needed
./mvnw verify    # also controller and end-to-end tests; the end-to-end tests need PostgreSQL
```

The end-to-end tests make their own data and roll it back, so they pass against any migrated test database. The tests that run the purge are the exception: they commit their data and remove it afterwards, and the purge they run removes every competition in the database that was deleted longer ago than the retention. Never point them at a database whose data you need.

Frontend (from `app/frontend`):

```bash
npm run build    # type-check and production build; type errors fail it
```

Scoring agent (from `app/agent`; Go runs in a container):

```bash
docker run --rm -v "$PWD:/src" -w /src golang:1-bookworm go vet ./...
docker run --rm -u 1000:1000 -e GOCACHE=/tmp/gocache -v "$PWD:/src" -w /src golang:1-bookworm go test -race ./...
docker build -t arbitaja-agent .
```

Run the tests as a non-root user: the local-run tests skip as root. Install `pwsh` in the test environment to exercise PowerShell on Linux. Use a Windows host for the Windows PowerShell and cmd tests.

### Permission and role checks

From `app/frontend`, use Node.js 24 and a disposable local stack with the default roles, the `admin` username and the example HTTP cookie settings for development. Export `ARBITAJA_TEST_URL` (for example, `http://localhost:3000`) and `ARBITAJA_TEST_ADMIN_PASSWORD` for that stack. The first test compares the [permission table](admin/users-roles-permissions.md#permission-keys) with the API. The browser tests check the suggested competition manager role, concurrent role changes, delayed responses and loss of restore access. They also check organizer selection, role assignments, partial saves and deleted competitions. They create users, roles, competitions and scores. Discard the test database afterwards.

```bash
node --test tests/permissionDocs.mjs
npm install --prefix tests --no-save --no-package-lock @playwright/test@1.66.1
./tests/node_modules/.bin/playwright install chromium
node tests/sessionRoles.mjs
node --test tests/competitionAdmin.mjs
```

## Updating dependencies

Each Monday, Dependabot checks Maven, npm, Go modules, GitHub Actions and Docker images. It groups minor and patch updates for each ecosystem in pull requests against `devel`. See [security updates](security.md#keeping-dependencies-up-to-date) for the separate checks on `main`.

Check each proposed version against decisions 0021 and 0034 before you merge it.

- Use only long-term support (LTS) releases of Java and Node.js. Keep the Temurin images and `java.version` in `pom.xml` on the same Java major version.
- Use the stable nginx line. For a new PostgreSQL major version, follow the [dump and restore procedure](operations/maintenance.md#moving-from-postgresql-17-to-19).
- Check the Docker `ignore` rules in [dependabot.yml](../.github/dependabot.yml) when you change an image name or release line. Use the [full repository name without the registry](https://docs.github.com/en/code-security/reference/supply-chain-security/dependabot-options-reference#ignore). For example, `docker.io/library/eclipse-temurin` requires `library/eclipse-temurin`. The current Java rules exclude 26 through 28. They permit Java 25 patches and Java 29. Update the ranges when you move to the next LTS release.
- Keep TypeScript on version 5 until `openapi-typescript` and `vue-tsc` support a later major version. This is the only version exclusion outside Docker.

The backend images use the Maven wrapper. Check `app/backend/.mvn/wrapper/maven-wrapper.properties` for Maven updates. To change the version, run `./mvnw wrapper:wrapper -Dmaven=<version>` in `app/backend`.

Run `./mvnw verify` with a test PostgreSQL database and `npm run build`. For an image update, also build the development and production Compose profiles.

## Changing the API

1. Change the backend controller or DTO.
2. Run `npm run generate:api` against a running backend, to regenerate the frontend's TypeScript types.
3. Update `app/frontend/src/services/api.ts`.

If the endpoint must work without a login, add it to `app.public-apis`; see [security.md](security.md). `POST /v2/scoring/history` is used by outside scripts, so keep its request and responses compatible ([app/add_history.md](app/add_history.md)).

## Branches, commits and pull requests

- **Branches:** `feat/<issue>-<desc>`, `fix/<desc>` or `refactor/<desc>`.
- **Commits:** start with `feat:`, `fix:`, `refacto:`, `docs:` or `maintain:`, followed by a short summary. A larger commit lists its changes in the body.
- **Pull requests:** target **`devel`**. `main` is the release branch.
- **Releases:** publishing a GitHub release runs `.github/workflows/agent-release.yml`, which tests the scoring agent and attaches `arbitaja-agent-linux-amd64`, `arbitaja-agent-windows-amd64.exe` and `SHA256SUMS`, built with the release tag as the agent's version ([operations/scoring-agent.md](operations/scoring-agent.md#download)). Name the tag as the version you want the agent to print.
- **Release notes:** a change people or scripts notice adds a line under **Unreleased** in [release-notes.md](release-notes.md), in the same pull request. When a release is published, that section gets the tag's name and becomes the release's description.

## Agent docs and symlinks

Instructions for coding agents are in `AGENTS.md` and `.ai/`. For Claude Code, `.claude/rules` and `.claude/skills` are symlinks to `.ai/`. On Windows, clone with symlinks enabled (`git config --global core.symlinks true`, plus Developer Mode or an administrator shell). Without them, git writes the links as small text files, and Claude Code loads no project rules.

## Documentation

Update the documentation in the same change as the code.

- **What the app does, and how to run it:** pages in this `docs/` folder. Update the page's `Checked against code` date.
- **How the code is built:** `.ai/rules/`.
- **Why something deliberate is the way it is:** a decision record in `.ai/decisions/`.

The page format is in [README.md](README.md#writing-a-page).
