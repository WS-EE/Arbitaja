//go:build unix

package transport

import (
	"context"
	"errors"
	"os"
	"strings"
	"testing"
	"time"
)

func TestLocalRunsWithVariablesAndArgs(t *testing.T) {
	if runningAsRoot() {
		t.Skip("runs as root: local checks are refused without local_user")
	}
	t.Setenv("ARBITAJA_AGENT_KEY", "arb_secret")
	local := &Local{}
	raw, err := local.Run(context.Background(), LocalRun{
		Interpreter: "sh", Ext: ".sh",
		Script:  "echo \"$ARB_TARGET $1\"; env; pwd; exit 4\n",
		Args:    []string{"two words"},
		Env:     []string{"ARB_TARGET=10.0.7.10"},
		Timeout: 5 * time.Second,
	})
	if err != nil {
		t.Fatal(err)
	}
	out := string(raw.Stdout)
	if raw.ExitCode != 4 || !strings.HasPrefix(out, "10.0.7.10 two words\n") {
		t.Fatalf("exit %d, output %q", raw.ExitCode, out)
	}
	if strings.Contains(out, "arb_secret") {
		t.Fatal("the agent's key leaked into the script's environment")
	}
	lines := strings.Split(strings.TrimSpace(out), "\n")
	dir := lines[len(lines)-1]
	if _, err := os.Stat(dir); !os.IsNotExist(err) {
		t.Fatalf("the run directory %s must be deleted after the run", dir)
	}
}

func TestLocalTimeoutKillsTheScriptAndWhatItStarted(t *testing.T) {
	if runningAsRoot() {
		t.Skip("runs as root")
	}
	local := &Local{}
	started := time.Now()
	raw, err := local.Run(context.Background(), LocalRun{
		Interpreter: "sh", Ext: ".sh", Script: "sleep 30 & sleep 30\n", Timeout: 300 * time.Millisecond,
	})
	if err != nil {
		t.Fatal(err)
	}
	if !raw.TimedOut {
		t.Fatal("want TimedOut")
	}
	if time.Since(started) > 5*time.Second {
		t.Fatal("the timeout didn't stop the script")
	}
}

func TestLocalMissingInterpreterCannotRun(t *testing.T) {
	local := &Local{}
	_, err := local.Run(context.Background(), LocalRun{Interpreter: "no-such-interpreter", Ext: ".x", Timeout: time.Second})
	if !errors.Is(err, ErrCannotRun) {
		t.Fatalf("err = %v, want ErrCannotRun", err)
	}
}

func TestLocalAsRootWithoutRunAsIsRefused(t *testing.T) {
	if !runningAsRoot() {
		t.Skip("needs root")
	}
	_, err := (&Local{}).Run(context.Background(), LocalRun{Interpreter: "sh", Ext: ".sh", Script: "id", Timeout: time.Second})
	if !errors.Is(err, ErrCannotRun) || !strings.Contains(err.Error(), "local_user") {
		t.Fatalf("err = %v", err)
	}
}
