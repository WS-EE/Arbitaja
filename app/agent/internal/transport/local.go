package transport

import (
	"context"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"time"
)

// Local runs scripts on the agent host, in a fresh private directory that is deleted after the run.
//
// The script gets only the ARB_ variables and a few basics (PATH, LANG, …), never the agent's own
// environment, which may hold its key. When the agent runs as root, scripts run as RunAs instead; without
// RunAs, local checks are refused, so a check can't act as root on the agent host.
type Local struct {
	TempDir string
	RunAs   *Account
}

// Account is the unprivileged user local scripts run as.
type Account struct {
	Name     string
	UID, GID uint32
}

// keptEnv are the variables of the agent's environment a local script gets.
var keptEnv = []string{"PATH", "LANG", "LC_ALL", "TZ", "SYSTEMROOT", "COMSPEC", "PATHEXT", "WINDIR"}

// LocalRun is one run on the agent host.
type LocalRun struct {
	Interpreter   string
	Ext           string
	Before        []string // interpreter arguments before the file name
	Script        string
	Args          []string
	Env           []string // NAME=value
	ObserveStdout func([]byte)
	Timeout       time.Duration
}

// Run writes the script to a private file, runs it with a timeout and deletes it.
func (l *Local) Run(ctx context.Context, run LocalRun) (Raw, error) {
	if runningAsRoot() && l.RunAs == nil {
		return Raw{}, CannotRun("the agent runs as root: set local_user in its configuration so local checks run unprivileged")
	}
	path, err := exec.LookPath(interpreterBinary(run.Interpreter))
	if err != nil {
		return Raw{}, CannotRun(fmt.Sprintf("the interpreter %s isn't installed on the agent host", run.Interpreter))
	}
	dir, err := os.MkdirTemp(l.TempDir, "arbitaja-run-")
	if err != nil {
		return Raw{}, CannotRun("creating a directory for the script: " + err.Error())
	}
	defer os.RemoveAll(dir)
	file := filepath.Join(dir, "check"+run.Ext)
	if err := os.WriteFile(file, []byte(run.Script), 0o600); err != nil {
		return Raw{}, CannotRun("writing the script: " + err.Error())
	}
	if err := l.handOver(dir, file); err != nil {
		return Raw{}, CannotRun("handing the script to " + l.RunAs.Name + ": " + err.Error())
	}

	args := append(append(append([]string{}, run.Before...), file), run.Args...)
	runCtx, cancel := context.WithTimeout(ctx, run.Timeout)
	defer cancel()
	cmd := exec.CommandContext(runCtx, path, args...)
	cmd.Dir = dir
	cmd.Env = append(baseEnv(dir), run.Env...)
	var stdout, stderr limitedBuffer
	stdout.observe = run.ObserveStdout
	cmd.Stdout, cmd.Stderr = &stdout, &stderr
	cmd.WaitDelay = 2 * time.Second
	l.isolate(cmd)

	started := time.Now()
	err = cmd.Run()
	raw := output(&stdout, &stderr, started)
	if runCtx.Err() != nil {
		raw.TimedOut = true
		raw.ExitCode = -1
		return raw, nil
	}
	var exitErr *exec.ExitError
	switch {
	case err == nil:
	case errors.As(err, &exitErr):
		raw.ExitCode = exitErr.ExitCode()
	default:
		return raw, CannotRun("running the script: " + err.Error())
	}
	return raw, nil
}

func interpreterBinary(interpreter string) string {
	if interpreter == "cmd" && runtime.GOOS == "windows" {
		return "cmd.exe"
	}
	return interpreter
}

func baseEnv(home string) []string {
	env := []string{"HOME=" + home, "TMPDIR=" + home}
	if runtime.GOOS == "windows" {
		env = append(env, "TEMP="+home, "TMP="+home, "USERPROFILE="+home)
	}
	for _, name := range keptEnv {
		if value, ok := os.LookupEnv(name); ok {
			env = append(env, name+"="+value)
		}
	}
	return env
}
