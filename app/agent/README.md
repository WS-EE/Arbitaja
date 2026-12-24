# Arbitaja scoring agent

The agent runs a competition's checks inside the competition network and reports the outcomes to Arbitaja (spec 0023). It only connects out to Arbitaja over HTTPS, and the SSH logins for competitors' machines stay in its own configuration.

- Installing, configuring and running it: [docs/operations/scoring-agent.md](../../docs/operations/scoring-agent.md)
- The API it speaks: [docs/app/scoring-agents.md](../../docs/app/scoring-agents.md)
- Setting up checks in the app: [docs/admin/running-a-competition.md](../../docs/admin/running-a-competition.md)
- Rules for changing the code: [.ai/rules/agent.md](../../.ai/rules/agent.md)

Each GitHub release carries the Linux and Windows (amd64) binaries of the same version, built by `.github/workflows/agent-release.yml`.

```bash
docker build -t arbitaja-agent .
docker run --rm --init -e ARBITAJA_AGENT_KEY=arb_... -v /etc/arbitaja-agent:/etc/arbitaja-agent:ro \
  -v arbitaja-agent-state:/var/lib/arbitaja-agent arbitaja-agent
```

`config.example.json` lists every setting.
