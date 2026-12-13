/**
 * Help for writing check scripts (spec 0030), per interpreter: how a script reads the values Arbitaja passes
 * (environment variables ARB_TARGET, ARB_COMPETITOR_ID, ARB_VAR_<NAME>) and the check's arguments, with a
 * short example. The agent sets the same variables locally and over SSH (app/agent/internal/script).
 */
export type ScriptHelp = { target: string; competitor: string; variable: string; args: string; example: string }

const posix: ScriptHelp = {
    target: '$ARB_TARGET',
    competitor: '$ARB_COMPETITOR_ID',
    variable: '$ARB_VAR_TEAM',
    args: '$1, $2, … ("$@" for all)',
    example: `# Passes (exit 0) when the competitor's web server answers on their domain.
curl -fsS --max-time 5 "http://$ARB_VAR_DOMAIN/" > /dev/null
`,
}

const powershell: ScriptHelp = {
    target: '$env:ARB_TARGET',
    competitor: '$env:ARB_COMPETITOR_ID',
    variable: '$env:ARB_VAR_TEAM',
    args: '$args[0], $args[1], …',
    example: `# Prints the computer name; match it with "exact" against team{{team}}.
$env:COMPUTERNAME
`,
}

export const scriptHelp: Record<string, ScriptHelp> = {
    bash: posix,
    sh: posix,
    python3: {
        target: 'os.environ["ARB_TARGET"]',
        competitor: 'os.environ["ARB_COMPETITOR_ID"]',
        variable: 'os.environ["ARB_VAR_TEAM"]',
        args: 'sys.argv[1:]',
        example: `import os, socket
# Exit 0 (pass under exit_code) when port 443 of the target answers.
socket.create_connection((os.environ["ARB_TARGET"], 443), timeout=5).close()
`,
    },
    powershell,
    pwsh: powershell,
    cmd: {
        target: '%ARB_TARGET%',
        competitor: '%ARB_COMPETITOR_ID%',
        variable: '%ARB_VAR_TEAM%',
        args: '%~1, %~2, … (each comes in double quotes; %~1 removes them)',
        example: `@echo off
rem Prints the team file; match it with "exact" against team{{team}}.
type C:\\team.txt
`,
    },
}

/** What makes a run pass, per match rule (docs/app/scoring-agents.md#match-rules). */
export const matchRuleHelp: Record<string, string> = {
    exit_code: 'passes when the script exits with 0',
    exact: 'passes when the output, trimmed, equals the expected output',
    contains: 'passes when the output contains the expected output',
    wildcard: 'passes when the trimmed output matches the expected output (* any text, ? one character)',
    regex: 'passes when the output, without its final line breaks, matches the RE2 expression',
}
