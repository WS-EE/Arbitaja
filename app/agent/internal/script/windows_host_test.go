package script_test

import (
	"context"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"testing"
	"time"

	"github.com/WS-EE/arbitaja/app/agent/internal/script"
	"github.com/WS-EE/arbitaja/app/agent/internal/transport"
)

// These tests run the agent's real SSH commands against a Windows host, through the agent's own SSH
// transport. They run only when ARBITAJA_TEST_WINDOWS_HOST is set:
//
//	ARBITAJA_TEST_WINDOWS_HOST=10.0.0.5 ARBITAJA_TEST_WINDOWS_USER=Administrator \
//	ARBITAJA_TEST_WINDOWS_KEY=/path/to/id_ed25519 go test -run Windows ./internal/script/
//
// The host needs OpenSSH Server with key login; pwsh (PowerShell 7) is tested when it is installed.
func windowsHost(t *testing.T) func(interpreter, body string, vars []script.Var, args []string) transport.Raw {
	t.Helper()
	host := os.Getenv("ARBITAJA_TEST_WINDOWS_HOST")
	if host == "" {
		t.Skip("ARBITAJA_TEST_WINDOWS_HOST isn't set")
	}
	auth, err := transport.LoadAuth([]string{os.Getenv("ARBITAJA_TEST_WINDOWS_KEY")}, "")
	if err != nil {
		t.Fatal(err)
	}
	keys, err := transport.LoadHostKeys(filepath.Join(t.TempDir(), "known_hosts"), transport.AcceptNew)
	if err != nil {
		t.Fatal(err)
	}
	ssh := &transport.SSH{HostKeys: keys, ConnectTimeout: 10 * time.Second}
	login := transport.SSHLogin{User: os.Getenv("ARBITAJA_TEST_WINDOWS_USER"), Port: 22, Auth: auth}
	return func(interpreter, body string, vars []script.Var, args []string) transport.Raw {
		t.Helper()
		remote, err := script.ForSSH(interpreter, body, vars, args)
		if err != nil {
			t.Fatal(err)
		}
		raw, err := ssh.Run(context.Background(), transport.SSHRun{Address: host, Target: login,
			Command: remote.Command, Stdin: remote.Stdin, Timeout: 60 * time.Second})
		if err != nil {
			t.Fatal(err)
		}
		if raw.TimedOut {
			t.Fatalf("%s timed out", interpreter)
		}
		return raw
	}
}

var windowsTricky = []string{
	"plain", "it's", `"double"`, "$HOME", "`id`", "$(id)", `back\slash`, "line\nbreak", "tab\there",
	"semi;colon && x || y", "ünïcödé ✓", "'; rm -rf / #", "%PATH%", "!bang!", "\u2019smart\u2018",
}

func varsOf(values []string) []script.Var {
	vars := make([]script.Var, len(values))
	for i, v := range values {
		vars[i] = script.Var{Name: "ARB_VAR_V" + string(rune('A'+i)), Value: v}
	}
	return vars
}

func TestWindowsPowerShell(t *testing.T) {
	run := windowsHost(t)
	body := "$out = [Console]::OpenStandardOutput()\n" +
		"function W($s) { $b = [Text.Encoding]::UTF8.GetBytes([string]$s + [char]0); $out.Write($b, 0, $b.Length) }\n" +
		"Get-ChildItem env: | Where-Object Name -clike 'ARB_VAR_V*' | Sort-Object Name | ForEach-Object { W $_.Value }\n" +
		"foreach ($a in $args) { W $a }\n$out.Flush()\n"
	args := []string{"it's", "two words", "$(id)", "", "‘smart’", "-Force", "--"}
	interpreters := []string{"powershell"}
	if out := run("powershell", "[bool](Get-Command pwsh -ErrorAction SilentlyContinue)", nil, nil); strings.TrimSpace(string(out.Stdout)) == "True" {
		interpreters = append(interpreters, "pwsh")
	}
	for _, interpreter := range interpreters {
		t.Run(interpreter, func(t *testing.T) {
			raw := run(interpreter, body, varsOf(windowsTricky), args)
			got := strings.Split(string(raw.Stdout), "\x00")
			got = got[:len(got)-1]
			want := append(append([]string{}, windowsTricky...), args...)
			if !reflect.DeepEqual(got, want) {
				t.Errorf("round trip\ngot  %q\nwant %q", got, want)
			}
			if len(raw.Stderr) > 0 {
				t.Errorf("standard error isn't empty: %q", raw.Stderr)
			}
			for body, code := range map[string]int{"exit 3": 3, "cmd /c exit 4": 4, "Write-Output ok": 0, "throw 'boom'": 1} {
				if got := run(interpreter, body, nil, nil).ExitCode; got != code {
					t.Errorf("%q: exit %d, want %d", body, got, code)
				}
			}
			long := run(interpreter, "# "+strings.Repeat("x", 40000)+"\n'long ok'\n", nil, nil)
			if strings.TrimSpace(string(long.Stdout)) != "long ok" {
				t.Errorf("long script: %q", long.Stdout)
			}
			empty := run(interpreter, "if ([string]::IsNullOrEmpty($env:ARB_TARGET)) { 'empty' } else { 'set' }", script.Env("", 7, nil), nil)
			if strings.TrimSpace(string(empty.Stdout)) != "empty" {
				t.Errorf("ARB_TARGET without a target host: %q", empty.Stdout)
			}
		})
	}
}

func isASCII(s string) bool {
	for _, r := range s {
		if r > 0x7e {
			return false
		}
	}
	return true
}

func TestWindowsCmd(t *testing.T) {
	run := windowsHost(t)
	// Values outside the OEM code page (ü, ✓, smart quotes) change in a batch file, so only ASCII here.
	var values []string
	for _, v := range windowsTricky {
		if !strings.ContainsAny(v, "\"\n") && isASCII(v) {
			values = append(values, v)
		}
	}
	raw := run("cmd", "@set ARB_VAR_\n", varsOf(values), nil)
	var got []string
	for _, line := range strings.Split(strings.ReplaceAll(string(raw.Stdout), "\r\n", "\n"), "\n") {
		if i := strings.Index(line, "="); i > 0 {
			got = append(got, line[i+1:])
		}
	}
	if !reflect.DeepEqual(got, values) {
		t.Errorf("variables\ngot  %q\nwant %q", got, values)
	}
	if len(raw.Stderr) > 0 {
		t.Errorf("standard error isn't empty: %q", raw.Stderr)
	}

	args := []string{"a", "x=1", "a,b", "--port=8080", "C:/dir", "u@h", "+1", "-f"}
	// An LF-only script with goto, as the script editor saves it.
	raw = run("cmd", "@echo off\n:loop\nif \"%~1\"==\"\" goto :eof\necho(%~1\nshift\ngoto loop\n", nil, args)
	if got := strings.Fields(strings.ReplaceAll(string(raw.Stdout), "\r", "")); !reflect.DeepEqual(got, args) {
		t.Errorf("arguments\ngot  %q\nwant %q", got, args)
	}
	if got := run("cmd", "@exit /b 3\n", nil, nil).ExitCode; got != 3 {
		t.Errorf("exit /b 3: exit %d", got)
	}
	empty := run("cmd", "@if defined ARB_TARGET (echo set) else (echo empty)\n", script.Env("", 7, nil), nil)
	if strings.TrimSpace(string(empty.Stdout)) != "empty" {
		t.Errorf("ARB_TARGET without a target host: %q", empty.Stdout)
	}
	left := run("powershell", "(Get-ChildItem ([IO.Path]::GetTempPath()) -Filter 'arbitaja-*.cmd' | Measure-Object).Count", nil, nil)
	if strings.TrimSpace(string(left.Stdout)) != "0" {
		t.Errorf("temporary .cmd files left: %q", left.Stdout)
	}
}
