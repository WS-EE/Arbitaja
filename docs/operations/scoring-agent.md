# Running a scoring agent

Audience: operators, organisers · Describes: `app/agent/` (`cmd/arbitaja-agent`, `internal/config`, `internal/builtin`, `Dockerfile`, `config.example.json`), `.github/workflows/agent-release.yml`, the `agent` service of `app/docker-compose.yaml` · Checked against code: 2026-12-24

A scoring agent runs checks and [reports outcomes](../app/scoring-agents.md) to Arbitaja. Use a static binary (Linux, Windows or macOS) or a small Docker image. No separate runtime is necessary.

A standalone agent usually runs in the competition network. For targets accessible from the Arbitaja server, you can use the [Server Built-in Agent](#server-built-in-agent).

## Before you start

1. Open **Admin → Competitions → All competitions → Edit** or **Checks → Set up checks and agents** on the competition page.
2. Register an agent under **Agents** (`MANAGE_SCORING_AGENTS`). Copy the key immediately. Arbitaja shows it once.
3. [Set up target hosts, scripts, checks and competitor variables](../admin/running-a-competition.md) there (`MANAGE_SCORING_CHECKS`).
4. Select an agent host in the competition network. It must reach targets directly or through jump hosts. It must also have HTTPS access to Arbitaja, directly or through a web proxy.

## Download

Use the same release as the server. The API can change between releases. On publication, `.github/workflows/agent-release.yml` adds these files to GitHub (`WS-EE/arbitaja`, **Releases**).

| File | For |
| :--- | :--- |
| `arbitaja-agent-linux-amd64` | Linux on x86-64 |
| `arbitaja-agent-windows-amd64.exe` | Windows on x86-64 |
| `SHA256SUMS` | checksums for the two files |

Examine the download with `sha256sum -c --ignore-missing SHA256SUMS` (Linux) or `Get-FileHash` (Windows). On Linux, make the file executable (`chmod +x`). Examine the tag with `arbitaja-agent -version`.

For missing files, a repository administrator can select **Actions → Agent release binaries → Run workflow** with the tag.

## Build

Run these commands from `app/agent`. Go runs in a container.

For a Docker image, use this command.

```bash
docker build -t arbitaja-agent --build-arg VERSION=1.0.0 .
```

For a standalone binary, use this command.

```bash
docker run --rm -v "$PWD:/src" -w /src -e CGO_ENABLED=0 golang:1-bookworm \
  go build -trimpath -ldflags "-s -w -X main.version=1.0.0" -o arbitaja-agent ./cmd/arbitaja-agent
```

For Windows, add `-e GOOS=windows`. Name the output `arbitaja-agent.exe`. For ARM64, add `-e GOARCH=arm64`.

The Alpine image includes `bash`, `curl`, `dig`, `nc` and `python3` for `local` checks. Add other tools to your `Dockerfile`.

## Configure

1. Open **Agents → Configuration** on the competition admin page. Select **Copy** or **Download**.
2. Save the JSON as `/etc/arbitaja-agent/config.json` or specify another file with `-config`.
3. Supply SSH usernames and key files locally. The agent does not send its configuration to Arbitaja.

The template includes the server address and one `ssh.hosts` entry for each target of assigned `ssh` checks. This includes checks assigned through competition and competitor defaults. Hosts with a jump host include `jump`. See [`config.example.json`](../../app/agent/config.example.json) for all fields.

Each poll supplies checks, scripts, addresses, jump hosts, round interval and concurrency. Add a login for a new target only if `ssh.default` is insufficient. Use `-check` to identify missing usernames or keys and the settings to change.

The agent stops on these errors.

- Unknown fields.
- Extra data after the JSON object, such as a second copy (`<file>: unexpected data after the configuration`).
- Ports outside 0–65535 in `ssh.default`, `ssh.default_jump` or a host (example `ssh.default: port out of range`).

| Field | Meaning |
| :--- | :--- |
| `server_url` | Browser API address, for example `https://arbitaja.example.ee/api/`. Use `https` and the `/api/` prefix. |
| `api_key_file` | Agent key file. The environment variable `ARBITAJA_AGENT_KEY` takes precedence. |
| `proxy_url` | Web proxy for Arbitaja only, for example `http://proxy.example:3128`. An empty value uses `HTTPS_PROXY` and `NO_PROXY`. SSH bypasses it. |
| `ca_file` | Additional PEM certificate for a private CA |
| `known_hosts` | OpenSSH file for targets and jump hosts. With `accept-new`, the file can be empty or absent. The agent appends learned keys. In Docker, use the writable `/var/lib/arbitaja-agent`. With `strict`, supply all keys. |
| `host_key_checking` | [Host key policy](#host-keys-and-jump-hosts) |
| `local_user` | Account for `local` checks when the agent runs as root. Without it, root cannot run local checks. |
| `temp_dir` | Temporary script directory for `local` checks. The default is the system directory for temporary files. The agent deletes scripts after use. |
| `ssh.default` | Target login defaults for `user`, `port` (22), `identity_files` and `password_file` |
| `ssh.default_jump` | Same fields for jump hosts |
| `ssh.hosts.<name>` | Overrides for the named Arbitaja target and its `jump` login |
| `allow_plain_http` | Permits `http://` for tests or the built-in agent on the Compose network. The key travels without encryption. |

Prefer SSH keys to passwords. The agent cannot use keys with passphrases. It supplies passwords for password and keyboard-interactive authentication. Give only the agent user read access to the agent key, SSH keys and password files.

### Host keys and jump hosts

`host_key_checking` applies to jump hosts and targets (`.ai/decisions/0029.*`).

| Mode | Unknown host | Changed key |
| :--- | :--- | :--- |
| `accept-new` (default) | trusted, and its key appended to `known_hosts` | refused (`error`) |
| `strict` | refused (`error`) | refused (`error`) |
| `off` | trusted, nothing remembered | trusted |

With `accept-new`, the first machine to answer determines the trusted key. Compare the learned keys with the actual keys after the first round. If competitors can access other teams' addresses before that round, collect keys beforehand with `ssh-keyscan`. Use `strict`.

With `off`, any machine at a target address can pass its checks. The agent logs a warning at startup.

The agent ignores blank lines, `#` comments and `@cert-authority` lines. A file with only comments works like an empty file. Hashed names, patterns and `[host]:port` follow OpenSSH rules.

Different teams can use `10.0.0.10` behind different jump hosts. For separate keys, prefix the target with the jump host and `/`. The `accept-new` mode writes this format automatically.

```text
jump-7.ws.ee ssh-ed25519 AAAA…
jump-8.ws.ee ssh-ed25519 AAAA…
jump-7.ws.ee/10.0.0.10 ssh-ed25519 AAAA…team7
jump-8.ws.ee/10.0.0.10 ssh-ed25519 AAAA…team8
```

For a target behind a jump host, matching prefixed entries take precedence. If no prefix matches, the agent uses the plain address.

### PowerShell on Linux

For SSH checks, the agent sends names of empty variables. Some `pwsh` versions (for example, 7.4.2) delete variables on assignment of an empty string. The agent then starts a child PowerShell process on the target. It inherits empty variables and returns script output and exit status. Scripts and arguments travel through standard input.

### Windows targets

Use OpenSSH Server with `powershell`, `pwsh` or `cmd`. The agent starts `powershell -NoProfile -NonInteractive -EncodedCommand` or its `pwsh` equivalent. A short startup script reads standard input. For `cmd`, the agent creates a temporary `.cmd` file and deletes it after use.

For safe delivery to `cmd`, the agent rejects variables with double quotes or line breaks (`error`). Arguments permit only letters, digits and `_ . : / = , @ + -`. See [check scripts](../admin/running-a-competition.md#writing-check-scripts).

- `powershell` uses Windows PowerShell 5.1. For `pwsh`, install PowerShell 7. Add it to the machine `PATH`. Restart `sshd` so SSH sessions inherit the new `PATH`.
- From the agent host, check with `ssh <user>@<host> "pwsh -NoProfile -Command $PSVersionTable.PSVersion.ToString()"`.
- Tests in `app/agent/internal/script/windows_host_test.go` run on a specified Windows host. Previous tests used Windows Server 2022 with Windows PowerShell 5.1 and PowerShell 7.7.

## Check, then run

Give the unprivileged container user (UID 10001) read access to mounted files. Examine the configuration first.

```bash
docker run --rm -v /etc/arbitaja-agent:/etc/arbitaja-agent:ro arbitaja-agent -check
```

`-check` gets one assignment. It runs no scripts. It shows competition state, clock difference, checks and competitor addresses. A line with `!` identifies an incomplete target or jump host login.

Start the container with `--init`.

```bash
docker run -d --init --name arbitaja-agent --restart unless-stopped \
  -v /etc/arbitaja-agent:/etc/arbitaja-agent:ro -v arbitaja-agent-state:/var/lib/arbitaja-agent arbitaja-agent
```

If a local check times out, the agent stops the script and its process group. The init process collects orphaned child exit codes and frees process IDs. Recreate containers that lack `--init`.

For tests on the Arbitaja host, rootless Podman (pasta) copies host addresses into the container. The server name then points to the container (`connect: connection refused`). Add `--add-host <arbitaja name>:host-gateway` to the `run` commands. For a private CA (`certificate signed by unknown authority`), put its PEM file beside the configuration. Set `ca_file` to that file.

Run the standalone binary as an unprivileged user under systemd or a similar service manager. Use `-debug` to log each outcome and response.

## What it does

- The agent polls every 30 seconds. An unchanged assignment gives `304`. Rounds follow the Arbitaja clock from competition start until an organizer closes scoring, even after the end time.
- A revision change, closure or key refusal cancels queued checks. Active scripts can finish. Arbitaja [rejects outcomes](../app/scoring-agents.md#report-outcomes) during closure or after transfer to another agent. Polls continue. Rounds resume with the current assignment when scoring opens and the key works.
- Each round runs the assigned checks for each competitor, up to `concurrency` at once. The agent then waits the round interval. Each run opens separate SSH connections. Keep `concurrency` below the jump hosts' `MaxStartups`. OpenSSH can start refusals at 10 unauthenticated connections.
- The agent sends batches as runs finish. It keeps up to 10000 outcomes while Arbitaja is unavailable. Each report includes up to 4096 bytes each of stdout and stderr. See [match rules](../app/scoring-agents.md#match-rules) for larger outputs.
- After HTTP 413, the agent retries smaller batches. If a single outcome exceeds the limit, the agent logs its run ID and skips it. Examine the proxy request limit for `dropping outcome rejected as too large`.
- SSH connection or login failure gives `error` without a score change. A script timeout gives `fail`.

## At the end of the competition

Remove competitor access at the end time. The agent continues scoring until an organizer closes it under **Agents** on the competition admin page. Arbitaja shows a reminder. After closure, stop the agent. Remove its key and SSH credentials from the host. See [troubleshooting](../troubleshooting.md).

## Server Built-in Agent

Compose can run a **Server Built-in Agent** for all competitions (spec 0042). Use it for public services, accessible lab networks, practice competitions or trial checks. Organizers can set SSH logins in the browser without access to the server. See `.ai/decisions/0037.*` for risks.

### Turning it on

1. Set `BUILTIN_AGENT_ENABLED=true` in [`app/.env`](configuration.md).
2. Start the stack with `docker compose --profile prod --profile agent up -d --build` or use `--profile dev --profile agent`.

The backend adds the agent at competition creation and at startup for existing competitions. It excludes archived and deleted competitions. It writes keys and configuration automatically. Without the setting, the browser shows no new agent. Without the `agent` profile, the agent cannot run.

### What people do in the browser

- **Administrators** (`MANAGE_BUILTIN_AGENT`) use **Admin → System → Built-in agent**. Examine the last poll and version. Set host key policy (`accept-new`, `strict` or `off`) and default target and jump logins. Select the competitions that can use those logins. By default, none can. Check editors there can use default keys at any address the server can reach.
- **Organizers** with `MANAGE_SCORING_AGENTS` can select **Make default** under **Agents** or assign the agent to a competitor. Checks can name the agent directly. Use [**SSH logins**](../admin/running-a-competition.md#the-server-built-in-agent) for competition, host and jump logins, known keys and policy (`accept-new`, `strict` or server setting).

Host settings override competition defaults. Competition defaults override permitted server defaults. Private keys must use unencrypted OpenSSH or PEM format without a passphrase (maximum 16 KB). After you save a key or password, the page shows only its fingerprint, user and time.

### How it runs

Compose builds one `agent` container from `app/agent/Dockerfile`. Its init process (PID 1, `init: true`) collects terminated children after local timeouts to protect the 256-task limit.

The container runs `arbitaja-agent -keys-dir /run/arbitaja-agent/keys -config /run/arbitaja-agent/config/config.json`. Logs include `competition=<id>`.

- At startup, the agent waits for the backend and logs `waiting for the configuration Arbitaja's backend writes` once if `config.json` is absent.
- Each 30 seconds, it checks for `<competition id>.key`. A new file starts a runner. Removal stops it. A changed key restarts it.
- Each 5 seconds, it checks for configuration changes. The next run uses the new configuration. A reload failure produces a log entry and keeps the previous settings.
- It connects only through nginx on the `agent` network (`http://frontend:8080/api/` in prod, `http://proxy/api/` in dev), without direct database or backend access. Server routes and firewall rules control target access.

The backend and agent mount the same paths under `BUILTIN_AGENT_DIR`.

| Volume | Holds | Backend | Agent |
| :--- | :--- | :--- | :--- |
| `agent-keys` | `<competition id>.key`, the agent keys | writes | reads |
| `agent-config` | `config.json`, `secrets/` (SSH keys and passwords), `trusted/known_hosts-<id>` (host keys entered by hand), `forget/<id>` (learned keys to forget) | writes | reads |
| `agent-state` | `known_hosts-<id>` (host keys learned under `accept-new`), `forget-applied-<id>` | reads | writes |

Each runner uses only its competition's settings and host keys. Competitions can use different keys for the same address. After settings change, active and new checks continue to share that competition's learned keys.

The agent identifies removal requests by host, fingerprint and time. A reload, restart or request for another host cannot repeat a removal. Send another request to remove a key that the agent learned again.

**Upgrade the backend and agent together.** Older lists have one time for all entries. The agent keeps a key if it cannot identify a repeat request. After upgrade, check **Known host keys**. Repeat **Forget** if necessary.

At startup and every 5 minutes, the backend checks keys for renewal before expiry. It removes the key file after competition archive or deletion or agent deactivation.

Local checks run as `scripts` (unprivileged, UID 10002). The agent runs as root to read backend files and transfer scripts to that user. It retains only [five capabilities](../../.ai/decisions/0044.accepted.built-in-agent-capabilities.md), `CHOWN`, `DAC_OVERRIDE`, `KILL`, `SETUID` and `SETGID`. Compose sets `no-new-privileges`, a read-only image, `tmpfs` at `/tmp` and memory and PID limits. With mode `0700`, scripts cannot list or read volume directories.

Use `docker compose exec agent arbitaja-agent -keys-dir /run/arbitaja-agent/keys -config /run/arbitaja-agent/config/config.json -check` for all competitions with key files. Each `== competition <id>` section shows the `-check` results and identifies missing logins.

[Database backups](maintenance.md#backups) exclude SSH keys and passwords.
