---
paths:
  - "app/agent/**"
  - "docs/app/scoring-agents.md"
  - "docs/operations/scoring-agent.md"
  - ".github/workflows/agent-release.yml"
---

# Scoring agent (Go, `app/agent/`)

The agent runs a competition's checks inside the competition network and reports the outcomes to Arbitaja (spec 0023). It only connects out. A standalone agent's SSH credentials never leave its configuration (`decisions/0025.*`); the **Server Built-in Agent** (spec 0042) runs in the Compose stack with credentials the backend writes from the browser (`decisions/0037.*`, partly superseding 0025), and never becomes a competition's default agent by itself (`decisions/0038.*`). The API it speaks is a public contract in `docs/app/scoring-agents.md`; how to run it is in `docs/operations/scoring-agent.md`. Update both with changes here.

## Layout

```text
app/agent/
  cmd/arbitaja-agent/main.go    flags (-config, -keys-dir, -check, -debug, -version), wiring, local_user lookup
  internal/config/              the JSON configuration; unknown fields are refused; logins merge default < per host;
                                host_key_checking; Missing names an incomplete login; the built-in agent's
                                competitions section and ForCompetition (server default only with use_server_logins
                                < competition default < host)
  internal/api/                 the agent API client (X-API-KEY, ETag/If-None-Match, web proxy, extra CA)
  internal/match/               the match rules; Arbitaja builds the RE2 patterns, the agent never escapes
  internal/script/              per-interpreter preludes, quoting, the fixed remote commands, the PowerShell bootstrap
  internal/transport/           local runs, SSH with one jump host, known_hosts with scoped names
  internal/runner/              the poll loop, rounds, the executor (job → outcome) and the batching reporter
  internal/builtin/             -keys-dir mode: one runner per <competition id>.key, the folder and configuration
                                watched, per-competition host key files, forget lists
  Dockerfile, config.example.json
.github/workflows/agent-release.yml   on a published release: vet, test, build linux and windows amd64 with
                                      -X main.version=<tag>, attach them with SHA256SUMS
```

## Rules

- **One static binary, few dependencies:** the standard library plus `golang.org/x/crypto`. Build with `CGO_ENABLED=0`. Add a dependency only with a reason, and keep its licence free (`decisions/0021.*`).
- **Nothing variable goes on a command line.** Over SSH the command is a fixed string per interpreter (`script.ForSSH`); the script, the values and the arguments travel on standard input. Values reach scripts as environment variables (local) or through the quoting functions in `internal/script` (one per interpreter, each tested by running the interpreter where it exists). Add an interpreter only with its quoting function and a round-trip test.
- For `pwsh` over SSH, keep the command fixed and send empty variable names with the script. If Linux PowerShell deletes empty variables, pass them to a child process through its environment. Keep the Windows PowerShell bootstrap compatible with version 5.1.
- **Local scripts get no agent environment:** only the `ARB_` variables and `PATH`, `LANG`, `LC_ALL`, `TZ` (and the Windows basics). The agent's own environment holds its key. As root, local scripts run as `local_user` or are refused.
- **Host keys follow `host_key_checking`** (`transport.HostKeys.Policy`, `decisions/0029.*`): `accept-new` (the default) trusts and appends a host's first key, scoped `jump/target` behind a jump host, and refuses a changed one; `strict` refuses unknown hosts; `off` checks nothing and warns. Keep learning and checking under one lock, so concurrent first connections learn one key; appending to a known_hosts file and `Forget` rewriting it share that file's lock (`fileLock`), so a key learned meanwhile isn't lost. The algorithms asked for follow the known keys, as in OpenSSH (Go's default list when none is known).
- **Released binaries** come only from the release workflow, stamped with the release tag, so an agent always reports the server release it belongs to. Keep the file names stable: `docs/operations/scoring-agent.md` and operators' download scripts use them. A new platform goes into the workflow's build list and that page's table.
- **A check without a target host** (only `local`) arrives with `target_host` and `address` `null`, decoded as empty strings; the script gets `ARB_TARGET` set but empty.
- **A missing login names the setting to fill in** (`config.Missing`), in the run's `error` and in `-check`. `Executor.login` keeps only logins that loaded: a missing or unreadable key or password file is read again on the next run, so fixing it needs no restart.
- **`config.Load` refuses** unknown fields, anything but white space after the JSON object, and ports outside 0–65535 in `ssh.default`, `ssh.default_jump` and every host.
- **Outcomes:** a failure to connect, log in or start the interpreter is `error` (no score change); a timeout is `fail`; otherwise the match rule decides. A run cut short by shutdown isn't reported. Output is cut to 4 KB per stream for the report.
- Recheck the assignment revision after a queued job gets an execution slot. Keep one `transport.HostKeys` instance per competition across file reloads. See [agent operation](../../docs/operations/scoring-agent.md#what-it-does).
- **Arbitaja's clock** decides when rounds run: `Runner.Now` corrects for skew from `server_time` (or the `Date` header on `304`).
- The server answers outcome statuses in lowercase (`recorded`, `unchanged`, `held`, `refused`).
- **Built-in mode** (`-keys-dir`, spec 0042): `builtin.Supervisor` starts a runner per key file, restarts it when the key's content changes, stops it when the file goes, waits at start-up while `config.json` doesn't exist yet (one that exists but doesn't load is an error), and reloads it on change (a broken one keeps the previous; a changed connection setting restarts every runner). Each runner uses only `cfg.ForCompetition(id)`: never let one competition's section or host key files reach another's runner. Host keys: `trusted/known_hosts-<id>` (entered by hand) first, then the learned `known_hosts-<id>` in the state folder, the only file written; each entry in `forget/<id>` has a `# forgotten at <instant>` line followed by `<name> <fingerprint>`. Compare each request with `forget-applied-<id>` before removal. A change to another entry must not remove a key a second time. Copy the list after the removals succeed. As root it chowns the files it writes, and the state folder, to the keys folder's owner (the backend's user) and keeps the folder `0700`. Without `-keys-dir` nothing of this runs.

## Commands (no local Go needed)

```bash
cd app/agent
docker run --rm -v "$PWD:/src" -w /src golang:1-bookworm go vet ./...
docker run --rm -u 1000:1000 -e GOCACHE=/tmp/gocache -v "$PWD:/src" -w /src golang:1-bookworm go test -race ./...
docker build -t arbitaja-agent .
```

Run the tests as a non-root user: the local-run tests skip as root, because the agent refuses local checks as root without `local_user`. The SSH tests start SSH servers inside the test process (two jump hosts forwarding the same address to different targets), so they need no containers. The PowerShell tests run when `pwsh` is installed (install it in the container to run them; `powershell` is tested too when a `powershell` command exists). Windows itself is tested by `internal/script/windows_host_test.go` against a real host, only when its variables are set:

```bash
ARBITAJA_TEST_WINDOWS_HOST=10.0.0.5 ARBITAJA_TEST_WINDOWS_USER=Administrator \
ARBITAJA_TEST_WINDOWS_KEY=/path/to/id_ed25519 go test -run Windows ./internal/script/
```

Run it after any change to `internal/script` that touches `powershell`, `pwsh` or `cmd`: Windows PowerShell 5.1 behaves differently from PowerShell 7 on Linux (standard input over about 4 KB, splatting, code pages), and only a Windows host shows it.
