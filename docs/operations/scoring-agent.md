# Running a scoring agent

Audience: operators, organisers · Describes: `app/agent/` (`cmd/arbitaja-agent`, `internal/config`, `Dockerfile`, `config.example.json`), `.github/workflows/agent-release.yml` · Checked against code: 2026-12-13

The scoring agent runs a competition's checks inside the competition network and reports the outcomes to Arbitaja. It is one static binary (Linux, Windows, macOS) with no runtime to install, or a small Docker image. It isn't part of the Docker Compose stack, because it runs in the competition network, not next to Arbitaja. What it sends and receives is in [app/scoring-agents.md](../app/scoring-agents.md).

## Before you start

1. On the competition admin page (**Edit** in **Admin → Competitions**, or **Set up checks and agents** on the competition page's **Checks** tab), **Agents** tab, register an agent (needs `MANAGE_SCORING_AGENTS`). Copy the key: it is shown once.
2. Set up target hosts, scripts, checks and competitor variables there (needs `MANAGE_SCORING_CHECKS`). See [admin/running-a-competition.md](../admin/running-a-competition.md).
3. Pick the agent host: a machine in the competition network that reaches the targets (directly or through their jump hosts) and Arbitaja's address over HTTPS, directly or through a web proxy.

## Download

Every Arbitaja release on GitHub (`WS-EE/arbitaja`, **Releases**) carries the agent of the same version, built by `.github/workflows/agent-release.yml` when the release is published:

| File | For |
| :--- | :--- |
| `arbitaja-agent-linux-amd64` | Linux on x86-64 |
| `arbitaja-agent-windows-amd64.exe` | Windows on x86-64 |
| `SHA256SUMS` | the checksums of both |

Check the download with `sha256sum -c --ignore-missing SHA256SUMS` (Linux) or `Get-FileHash` (Windows), then make it executable (`chmod +x`). `arbitaja-agent -version` prints the release tag. Use the agent of the same release as the server: the agent API can change between releases. For a release that lacks the files, an admin of the repository runs the workflow by hand (**Actions → Agent release binaries → Run workflow**, with the tag).

## Build

For the Docker image, another system, or a build of your own, from `app/agent` (Go runs in a container, so no Go install is needed):

```bash
docker build -t arbitaja-agent --build-arg VERSION=1.0.0 .
```

For a bare binary instead:

```bash
docker run --rm -v "$PWD:/src" -w /src -e CGO_ENABLED=0 golang:1-bookworm \
  go build -trimpath -ldflags "-s -w -X main.version=1.0.0" -o arbitaja-agent ./cmd/arbitaja-agent
```

Add `-e GOOS=windows` (output `arbitaja-agent.exe`) or `-e GOARCH=arm64` to build for another system. The image is Alpine with `bash`, `curl`, `dig`, `nc` and `python3` for `local` checks; add what your scripts need in your own `Dockerfile`.

## Configure

The configuration is a JSON file (`/etc/arbitaja-agent/config.json` by default, `-config` to change it). Get it from the competition admin page → **Agents** → **Configuration**, which shows it as a code block with **Copy** and **Download**: it holds Arbitaja's address and an entry under `ssh.hosts` for every target host the agent's `ssh` checks use (with `jump` where the host has a jump host), counting the checks it runs as the default agent or as a competitor's own agent. Fill in the SSH users and key files; they never go through Arbitaja. [`config.example.json`](../../app/agent/config.example.json) shows every field. Unknown fields are refused, so a typo stops the agent with a message. So does anything after the JSON object (`<file>: unexpected data after the configuration`, often a pasted second copy) and a port below 0 or above 65535 in `ssh.default`, `ssh.default_jump` or a host (`ssh.default: port out of range`).

Everything else the agent needs (checks, scripts, addresses, jump hosts, round interval, concurrency) comes from Arbitaja with each poll, so a new target host needs a login in the file only if `ssh.default` doesn't fit it. `-check` lists every target host whose login lacks a user or a key, with the setting to fill in.

| Field | Meaning |
| :--- | :--- |
| `server_url` | Arbitaja's API address, the same `/api/` the browser uses: `https://arbitaja.example.ee/api/`. Must be `https`. |
| `api_key_file` | A file holding the agent key. `ARBITAJA_AGENT_KEY` in the environment takes its place. |
| `proxy_url` | A web proxy for reaching Arbitaja, `http://proxy.example:3128`. Empty: `HTTPS_PROXY` and `NO_PROXY` from the environment apply. Only Arbitaja traffic uses it, never SSH. |
| `ca_file` | An extra CA certificate (PEM), when Arbitaja's certificate comes from a private CA. |
| `known_hosts` | An OpenSSH `known_hosts` file for targets and jump hosts. Under `accept-new` it may start empty or missing, and learned keys are appended to it; in the Docker image put it on the writable `/var/lib/arbitaja-agent`. Under `strict` it must hold every key. |
| `host_key_checking` | `accept-new` (default), `strict` or `off`; see [Host keys and jump hosts](#host-keys-and-jump-hosts). |
| `local_user` | The user `local` checks run as when the agent runs as root. Without it, `local` checks are refused under root. |
| `temp_dir` | Where `local` scripts are written for the run (deleted after it). Default: the system's. |
| `ssh.default` | The SSH login for every target host: `user`, `port` (22), `identity_files`, `password_file`. |
| `ssh.default_jump` | The same, for every jump host. |
| `ssh.hosts.<name>` | Overrides for one target host name as named in Arbitaja, with its own `jump` login. |
| `allow_plain_http` | Allows an `http://` server URL. For tests only: the key then travels unencrypted. |

SSH keys with a passphrase aren't supported. Prefer keys to passwords; a password is answered to both password and keyboard-interactive logins. Keep the key file, the SSH keys and password files readable only by the agent's user.

Nothing from the configuration is ever sent to Arbitaja.

### Host keys and jump hosts

`host_key_checking` decides how the jump host's and the target's keys are checked (`.ai/decisions/0029.*`):

| Mode | Unknown host | Changed key |
| :--- | :--- | :--- |
| `accept-new` (default) | trusted, and its key appended to `known_hosts` | refused (`error`) |
| `strict` | refused (`error`) | refused (`error`) |
| `off` | trusted, nothing remembered | trusted |

Under `accept-new`, whoever answers at a target's address the first time is trusted from then on. Read the learned file after the first round and compare it with the real keys, or use `strict` with keys collected by `ssh-keyscan` beforehand when competitors could reach other teams' addresses before the agent's first round. `off` lets any machine answering at a target's address pass its checks; the agent warns about it at start.

Hashed names, patterns and `[host]:port` work as in OpenSSH; `@cert-authority` lines are ignored.

When competitors' networks overlap (every team's machine is `10.0.0.10` behind its own jump host), each target has a different key under the same address. Those lines carry the jump host in front, separated by `/`; `accept-new` writes them so, and by hand they look like this:

```text
jump-7.ws.ee ssh-ed25519 AAAA…
jump-8.ws.ee ssh-ed25519 AAAA…
jump-7.ws.ee/10.0.0.10 ssh-ed25519 AAAA…team7
jump-8.ws.ee/10.0.0.10 ssh-ed25519 AAAA…team8
```

For a target reached through a jump host, lines in this form are used when there are any; otherwise the plain address counts.

### Windows targets

Windows hosts are reached over OpenSSH Server, with `powershell`, `pwsh` or `cmd` scripts. The agent runs `powershell -NoProfile -NonInteractive -EncodedCommand` (or `pwsh`) with a short bootstrap that reads the script from standard input; a `cmd` script is written to a temporary `.cmd` file and deleted after the run. In a `cmd` script, a variable holding a double quote or a line break, or an argument with anything but letters, digits and `_ . : / = , @ + -`, is refused (the run reports `error`), because cmd can't receive it safely. How scripts read values and arguments on Windows is in [../admin/running-a-competition.md](../admin/running-a-competition.md#writing-check-scripts).

- `powershell` is the Windows PowerShell 5.1 every Windows has. For `pwsh`, install PowerShell 7 and put it on the machine `PATH`, then restart the `sshd` service: SSH sessions get the `PATH` it had when it started.
- Check with `ssh <user>@<host> "pwsh -NoProfile -Command $PSVersionTable.PSVersion.ToString()"` from the agent host.
- These were tested against Windows Server 2022 with Windows PowerShell 5.1 and PowerShell 7.7; the tests are in `app/agent/internal/script/windows_host_test.go` and run against any Windows host you name.

## Check, then run

```bash
docker run --rm -v /etc/arbitaja-agent:/etc/arbitaja-agent:ro arbitaja-agent -check
```

Lines starting with `!` name a target host or jump host whose login is incomplete.

`-check` fetches the assignment once and prints the competition's state, the clock skew, and every check with its competitors' addresses, without running anything. Then run it:

```bash
docker run -d --name arbitaja-agent --restart unless-stopped \
  -v /etc/arbitaja-agent:/etc/arbitaja-agent:ro -v arbitaja-agent-state:/var/lib/arbitaja-agent arbitaja-agent
```

The image runs as an unprivileged user (uid 10001), so the mounted files must be readable by it.

**On the same machine as Arbitaja** (for a test), rootless Podman's default network (pasta) copies the host's addresses into the container, so Arbitaja's own name points back at the container: `connect: connection refused`. Add `--add-host <arbitaja name>:host-gateway` to the `run` commands. If the certificate comes from a private CA, the image doesn't trust it either (`certificate signed by unknown authority`): put the CA's PEM file next to the configuration and set `ca_file` to it.

With the bare binary, run it as an unprivileged user under systemd or a similar service manager. `-debug` logs every outcome and Arbitaja's answer.

## What it does

- Polls the assignment every 30 seconds (an unchanged one costs a `304`).
- Runs rounds from the competition's start until agent scoring is closed, by Arbitaja's clock, also after the end time. Before the start and after closing it only polls. When Arbitaja refuses the key (disabled agent, revoked key, removed role), it stops rounds and keeps polling.
- Runs each check for each competitor, at most `concurrency` at a time, then waits the round interval.
- Reports outcomes in batches as runs finish, and keeps them (up to 10000) while Arbitaja can't be reached.
- A failed SSH connection or login reports `error`, which changes no score; a script past its timeout reports `fail`.
- Each run opens its own SSH connections. Keep `concurrency` under the jump hosts' `MaxStartups` (OpenSSH starts refusing at 10 unauthenticated connections).

## At the end of the competition

Cut competitors' access at the end time as usual. The agent keeps marking until an organiser closes agent scoring on the competition admin page (Agents tab), which Arbitaja reminds them to do. Then stop the agent and remove its key and SSH credentials from the host. See [troubleshooting.md](../troubleshooting.md) for common problems.
