// Package runner runs the agent: it polls the assignment, runs rounds of checks and reports the outcomes
// (spec 0023).
package runner

import (
	"context"
	"crypto/rand"
	"errors"
	"fmt"
	"strings"
	"sync"
	"time"
	"unicode/utf8"

	"github.com/WS-EE/arbitaja/app/agent/internal/api"
	"github.com/WS-EE/arbitaja/app/agent/internal/config"
	"github.com/WS-EE/arbitaja/app/agent/internal/match"
	"github.com/WS-EE/arbitaja/app/agent/internal/script"
	"github.com/WS-EE/arbitaja/app/agent/internal/transport"
	"golang.org/x/crypto/ssh"
)

// ReportedOutput is how much of standard output and of standard error goes to Arbitaja.
const ReportedOutput = 4096

const (
	defaultTimeout = 30 * time.Second
	maxTimeout     = 300 * time.Second
)

// Job is one check for one competitor.
type Job struct {
	Check  api.Check
	Script api.Script
	Target api.Target
}

// Executor runs jobs. Config, SSH and Local may be replaced while it runs with Update (the built-in agent
// reloads its configuration, spec 0042); a run uses what was set when it started.
type Executor struct {
	Config *config.Config
	SSH    *transport.SSH // nil under strict without known_hosts: ssh checks then report "error"
	Local  *transport.Local
	// Now is Arbitaja's clock, corrected for the agent's skew.
	Now func() time.Time

	mu     sync.Mutex
	logins map[string]loginResult
}

type loginResult struct {
	login transport.SSHLogin
	err   error
}

// Run runs a job and returns its outcome. ok is false when ctx ended during the run: nothing is reported
// then, because a stopped run says nothing about the competitor's work.
func (e *Executor) Run(ctx context.Context, job Job) (api.Outcome, bool) {
	out := api.Outcome{RunID: newRunID(), CheckID: job.Check.ID, CompetitorID: job.Target.CompetitorID, StartedAt: e.now()}
	var search *match.Search
	var observe func([]byte)
	if job.Check.MatchRule == "contains" {
		search = match.NewSearch(job.Target.ExpectedOutput)
		observe = search.Observe
	}
	raw, err := e.execute(ctx, job, observe)
	if ctx.Err() != nil {
		return out, false
	}
	out.DurationMs = int(raw.Duration / time.Millisecond)
	out.Stdout = cut(string(raw.Stdout))
	stderr := string(raw.Stderr)
	switch {
	case err != nil:
		out.Outcome = "error"
		stderr = note(stderr, err.Error())
	case raw.TimedOut:
		out.Outcome = "fail"
		stderr = note(stderr, fmt.Sprintf("the script ran past its timeout of %s", timeout(job.Check)))
	default:
		if missing := interpreterMissing(job, raw); missing != "" {
			out.Outcome = "error"
			stderr = note(stderr, missing)
			break
		}
		passed, merr := job.passes(raw, search)
		switch {
		case merr != nil:
			out.Outcome = "error"
			stderr = note(stderr, merr.Error())
		case passed:
			out.Outcome = "pass"
		default:
			out.Outcome = "fail"
		}
	}
	out.Stderr = cut(stderr)
	return out, true
}

func (job Job) passes(raw transport.Raw, search *match.Search) (bool, error) {
	if search != nil {
		return search.Found(), nil
	}
	if raw.StdoutTruncated && job.Check.MatchRule != "exit_code" {
		return false, fmt.Errorf("stdout exceeds %d bytes for the %s match rule", transport.MaxOutput, job.Check.MatchRule)
	}
	return match.Passes(job.Check.MatchRule, raw.ExitCode, string(raw.Stdout), job.Target.ExpectedOutput, job.Target.Pattern)
}

func (e *Executor) execute(ctx context.Context, job Job, observe func([]byte)) (transport.Raw, error) {
	interpreter := job.Script.Interpreter
	if !script.Known(interpreter) {
		return transport.Raw{}, fmt.Errorf("unknown interpreter %q", interpreter)
	}
	args, err := script.SplitArgs(job.Check.Args)
	if err != nil {
		return transport.Raw{}, err
	}
	vars := script.Env(job.Target.Address, job.Target.CompetitorID, job.Target.Variables)
	e.mu.Lock()
	local, sshRunner := e.Local, e.SSH
	e.mu.Unlock()
	switch job.Check.Transport {
	case "local":
		ext, before, err := script.LocalFile(interpreter)
		if err != nil {
			return transport.Raw{}, err
		}
		env := make([]string, len(vars))
		for i, v := range vars {
			env[i] = v.Name + "=" + v.Value
		}
		return local.Run(ctx, transport.LocalRun{
			Interpreter: interpreter, Ext: ext, Before: before, Script: job.Script.Body,
			Args: args, Env: env, Timeout: timeout(job.Check), ObserveStdout: observe,
		})
	case "ssh":
		if sshRunner == nil {
			return transport.Raw{}, transport.CannotRun("host_key_checking is strict: ssh checks need known_hosts in the agent's configuration")
		}
		remote, err := script.ForSSH(interpreter, job.Script.Body, vars, args)
		if err != nil {
			return transport.Raw{}, err
		}
		target, err := e.login(job.Check.TargetHost, false)
		if err != nil {
			return transport.Raw{}, transport.CannotRun(err.Error())
		}
		var jump transport.SSHLogin
		if job.Target.JumpAddress != "" {
			if jump, err = e.login(job.Check.TargetHost, true); err != nil {
				return transport.Raw{}, transport.CannotRun(err.Error())
			}
		}
		return sshRunner.Run(ctx, transport.SSHRun{
			Address: job.Target.Address, JumpAddress: job.Target.JumpAddress, Target: target, Jump: jump,
			Command: remote.Command, Stdin: remote.Stdin, Timeout: timeout(job.Check), ObserveStdout: observe,
		})
	}
	return transport.Raw{}, fmt.Errorf("unknown transport %q", job.Check.Transport)
}

// Update replaces the configuration, the SSH runner and the local runner from the next run on, and forgets
// the cached logins, so changed logins apply without a restart.
func (e *Executor) Update(cfg *config.Config, sshRunner *transport.SSH, local *transport.Local) {
	e.mu.Lock()
	defer e.mu.Unlock()
	e.Config, e.SSH, e.Local = cfg, sshRunner, local
	e.logins = nil
}

// login builds and caches the SSH login for a target host name or its jump host.
func (e *Executor) login(hostName string, jump bool) (transport.SSHLogin, error) {
	key := hostName
	if jump {
		key = "jump:" + hostName
	}
	e.mu.Lock()
	defer e.mu.Unlock()
	if cached, ok := e.logins[key]; ok {
		return cached.login, cached.err
	}
	settings := e.Config.TargetLogin(hostName)
	if jump {
		settings = e.Config.JumpLogin(hostName)
	}
	result := loginResult{}
	password, err := settings.Password()
	if missing := e.Config.Missing(hostName, jump); err == nil && missing != "" {
		err = errors.New(missing)
	}
	if err == nil {
		var auth []ssh.AuthMethod
		auth, err = transport.LoadAuth(settings.IdentityFiles, password)
		result.login = transport.SSHLogin{User: settings.User, Port: settings.Port, Auth: auth}
	}
	result.err = err
	// Only a working login is kept: a missing or unreadable key or password file is usually fixed next,
	// and the next run must read the files again (spec 0037).
	if err == nil {
		if e.logins == nil {
			e.logins = map[string]loginResult{}
		}
		e.logins[key] = result
	}
	return result.login, result.err
}

func (e *Executor) now() time.Time {
	if e.Now != nil {
		return e.Now()
	}
	return time.Now()
}

func timeout(c api.Check) time.Duration {
	t := time.Duration(c.TimeoutSeconds) * time.Second
	if t <= 0 {
		return defaultTimeout
	}
	if t > maxTimeout {
		return maxTimeout
	}
	return t
}

// interpreterMissing recognises a remote shell saying the interpreter doesn't exist: an "error", because
// the check couldn't judge the work. A script's own missing command stays a fail.
func interpreterMissing(job Job, raw transport.Raw) string {
	if job.Check.Transport != "ssh" {
		return ""
	}
	interpreter := job.Script.Interpreter
	if interpreter == "cmd" {
		interpreter = "powershell"
	}
	stderr := strings.ToLower(string(raw.Stderr))
	notFound := (raw.ExitCode == 127 && strings.Contains(stderr, "not found")) ||
		(raw.ExitCode != 0 && strings.Contains(stderr, "is not recognized"))
	if notFound && strings.Contains(stderr, interpreter) && len(raw.Stdout) == 0 {
		return "the interpreter " + interpreter + " isn't installed on the target"
	}
	return ""
}

func note(stderr, message string) string {
	line := "[arbitaja-agent] " + message
	if stderr == "" {
		return line
	}
	if len(stderr)+1+len(line) > ReportedOutput {
		// Keep the diagnosis in the report even if the script filled stderr.
		return line + "\n" + stderr
	}
	if !strings.HasSuffix(stderr, "\n") {
		stderr += "\n"
	}
	return stderr + line
}

// cut makes output valid UTF-8 and cuts it to ReportedOutput bytes at a character boundary.
func cut(s string) string {
	s = strings.ToValidUTF8(s, "�")
	if len(s) <= ReportedOutput {
		return s
	}
	end := ReportedOutput
	for end > 0 && !utf8.RuneStart(s[end]) {
		end--
	}
	return s[:end]
}

// newRunID makes a random (version 4) UUID.
func newRunID() string {
	var b [16]byte
	_, _ = rand.Read(b[:])
	b[6] = b[6]&0x0f | 0x40
	b[8] = b[8]&0x3f | 0x80
	return fmt.Sprintf("%x-%x-%x-%x-%x", b[0:4], b[4:6], b[6:8], b[8:10], b[10:16])
}
