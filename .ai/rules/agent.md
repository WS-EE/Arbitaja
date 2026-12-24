---
paths:
  - "app/agent/**"
  - ".github/workflows/agent-release.yml"
---

# Scoring agent (Go, `app/agent/`)

The Go agent runs checks in the competition network and reports outcomes to Arbitaja (spec 0023). It makes outbound connections only.

- Standalone agents keep SSH credentials in their local configuration (`decisions/0025.*`).
- The **Server Built-in Agent** runs in Compose. The backend writes credentials from the browser (spec 0042, `decisions/0037.*`, partial replacement of 0025). Only explicit selection makes it the competition default (`decisions/0038.*`).

With each change, update the public API contract in [`docs/app/scoring-agents.md`](../../docs/app/scoring-agents.md) and the [operating instructions](../../docs/operations/scoring-agent.md).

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

### Builds and releases

- Build one static binary with `CGO_ENABLED=0`. Use the standard library and `golang.org/x/crypto`. Each new dependency must have a reason and a free license (`decisions/0021.*`).
- Use only the release workflow for release binaries. It sets the server release tag as the agent version.
- Keep file names stable for download scripts and `docs/operations/scoring-agent.md`. Add each platform to the workflow build list and the download table on that page.

### Scripts and logins

- Keep variable data off command lines. Over SSH, `script.ForSSH` uses a fixed command for each interpreter. Send the script, values and arguments through standard input.
- Local scripts get values through environment variables. SSH uses one quoting function for each interpreter in `internal/script`. For each new interpreter, add the function and a round-trip test. Run the tests with each available interpreter.
- For `pwsh` over SSH, send the names of empty variables with the script. If Linux PowerShell deletes empty variables, pass them through the environment of a child process. Keep the Windows PowerShell bootstrap compatible with version 5.1.
- The agent environment contains its key. Give local scripts only `ARB_` variables, `PATH`, `LANG`, `LC_ALL`, `TZ` and basic Windows variables. As root, run local scripts as `local_user` or reject them.
- Only a `local` check can omit the target host. Decode `null` values for `target_host` and `address` as empty strings. Set `ARB_TARGET` to an empty string.
- `config.Load` rejects unknown fields and data after the JSON object except whitespace. It rejects ports outside 0–65535 in `ssh.default`, `ssh.default_jump` and each host.
- `config.Missing` identifies the missing login setting in the run's `error` and in `-check`. `Executor.login` keeps only successful loads. If a key or password file is missing or unreadable, the next run tries again. No restart is necessary.

### SSH host keys

Apply `host_key_checking` in `transport.HostKeys.Policy` (`decisions/0029.*`).

- `accept-new` (default) trusts and appends the first key. Use `jump/target` behind a jump host. Reject changed keys.
- `strict` rejects unknown hosts and changed keys. With `off`, skip checks and issue a warning.
- Use one lock for learning and checking. Concurrent first connections must learn one key. Use the same `fileLock` for appends to `known_hosts` and rewrites by `Forget` to keep newly learned keys.
- Request algorithms for known keys as OpenSSH does. If no key is known, use the Go default list.

### Rounds and outcomes

- Schedule rounds by Arbitaja time. `Runner.Now` corrects clock differences with `server_time` or the `Date` header for `304`.
- Check the assignment revision again when a queued job gets an execution slot. Keep one `transport.HostKeys` instance for each competition across file reloads. See [agent operation](../../docs/operations/scoring-agent.md#what-it-does).
- A connection, login or interpreter startup failure gives `error` without a score change. A timeout gives `fail`. In other cases, the match rule determines the outcome.
- Do not report a run that shutdown interrupts. Limit each output stream in the report to 4 KB. The server returns lowercase statuses (`recorded`, `unchanged`, `held`, `refused`).

### Built-in mode

These rules apply only with `-keys-dir` (spec 0042).

- `builtin.Supervisor` waits for `config.json` at startup. An existing file that fails to load causes an error. Reload on changes. If a reload fails, keep the previous configuration. A connection setting change restarts all runners.
- Start one runner for each key file. Restart it when the key content changes. Stop it when the file disappears.
- Each runner uses only `cfg.ForCompetition(id)` and its own competition's host key files. Read manual entries in `trusted/known_hosts-<id>` before learned keys in `known_hosts-<id>` in the state directory. Write only to the learned host key file.
- Each entry in `forget/<id>` has a `# forgotten at <instant>` line followed by `<name> <fingerprint>`. Compare each request with `forget-applied-<id>` before removal. A change to a different entry must not repeat a removal. Copy the list after successful removals.
- As root, give the keys directory owner (the backend user) ownership of the state directory and all files you write. Keep the state directory at `0700`.

## Commands (no local Go needed)

```bash
cd app/agent
docker run --rm -v "$PWD:/src" -w /src golang:1-bookworm go vet ./...
docker run --rm -u 1000:1000 -e GOCACHE=/tmp/gocache -v "$PWD:/src" -w /src golang:1-bookworm go test -race ./...
docker build -t arbitaja-agent .
```

Run tests as a non-root user. As root, the local tests skip because the agent rejects local checks without `local_user`.

- SSH tests start servers in the test process. Two jump hosts forward the same address to different targets. No separate containers are necessary.
- Install `pwsh` in the test container for PowerShell tests. Tests also use `powershell` when available.
- `internal/script/windows_host_test.go` tests a Windows host only when you set the variables below.

```bash
ARBITAJA_TEST_WINDOWS_HOST=10.0.0.5 ARBITAJA_TEST_WINDOWS_USER=Administrator \
ARBITAJA_TEST_WINDOWS_KEY=/path/to/id_ed25519 go test -run Windows ./internal/script/
```

Run this test after each change to `powershell`, `pwsh` or `cmd` in `internal/script`. Only a Windows host reveals differences between Windows PowerShell 5.1 and PowerShell 7 on Linux. Check standard input above approximately 4 KB, splatting and code pages.
