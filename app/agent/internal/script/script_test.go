package script

import (
	"bytes"
	"encoding/base64"
	"encoding/binary"
	"encoding/json"
	"os/exec"
	"reflect"
	"strings"
	"testing"
	"unicode/utf16"
)

// Values that break naive quoting.
var tricky = []string{
	"plain", "", "it's", `"double"`, "$HOME", "`id`", "$(id)", `back\slash`, "line\nbreak",
	"tab\there", "semi;colon && x || y", "ünïcödé ✓", "'; rm -rf / #", "%PATH%", "!bang!", "\u2019smart\u2018",
}

func TestEnvIsSortedAndUppercased(t *testing.T) {
	got := Env("10.0.7.10", 7, map[string]string{"team": "7", "domain": "team7.ws.ee"})
	want := []Var{{"ARB_TARGET", "10.0.7.10"}, {"ARB_COMPETITOR_ID", "7"}, {"ARB_VAR_DOMAIN", "team7.ws.ee"}, {"ARB_VAR_TEAM", "7"}}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("Env = %v, want %v", got, want)
	}
}

func TestEnvWithoutTargetHostKeepsAnEmptyTarget(t *testing.T) {
	got := Env("", 7, nil)
	want := []Var{{"ARB_TARGET", ""}, {"ARB_COMPETITOR_ID", "7"}}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("Env = %v, want %v", got, want)
	}
}

func TestSplitArgs(t *testing.T) {
	cases := map[string][]string{
		"":                                       nil,
		"a b  c":                                 {"a", "b", "c"},
		`--url 'http://x/?a=1&b=2'`:              {"--url", "http://x/?a=1&b=2"},
		`"two words" x`:                          {"two words", "x"},
		`"C:\Program Files\Example" "D:\qa\new"`: {`C:\Program Files\Example`, `D:\qa\new`},
		`"path\\" "say \"hi\""`:                  {`path\`, `say "hi"`},
		`"say \"hi\"" a\ b`:                      {`say "hi"`, "a b"},
		`'$HOME' "$HOME"`:                        {"$HOME", "$HOME"},
		`''`:                                     {""},
	}
	for in, want := range cases {
		got, err := SplitArgs(in)
		if err != nil {
			t.Fatalf("SplitArgs(%q): %v", in, err)
		}
		if !reflect.DeepEqual(got, want) {
			t.Fatalf("SplitArgs(%q) = %q, want %q", in, got, want)
		}
	}
	for _, bad := range []string{`'open`, `"open`, `trailing\`} {
		if _, err := SplitArgs(bad); err == nil {
			t.Fatalf("SplitArgs(%q) must fail", bad)
		}
	}
}

func TestQuotePowerShellDoublesEverySingleQuote(t *testing.T) {
	got := QuotePowerShell("it's \u2019x\u2018 $env:PATH")
	want := "'it''s \u2019\u2019x\u2018\u2018 $env:PATH'"
	if got != want {
		t.Fatalf("QuotePowerShell = %q, want %q", got, want)
	}
}

func TestCmdPrelude(t *testing.T) {
	got, err := Prelude("cmd", []Var{{"ARB_VAR_X", "a&b|c<d>e^f 100%"}}, []string{"--port=8080", "a/b"})
	if err != nil {
		t.Fatal(err)
	}
	want := "@setlocal DisableDelayedExpansion\r\n@set \"ARB_VAR_X=a&b|c<d>e^f 100%%\"\r\n"
	if got != want {
		t.Fatalf("Prelude = %q, want %q", got, want)
	}
	if _, err := Prelude("cmd", []Var{{"ARB_VAR_X", `a"&calc`}}, nil); err == nil {
		t.Fatal("a double quote must be refused for cmd")
	}
	if _, err := Prelude("cmd", []Var{{"ARB_VAR_X", "a\r\nb"}}, nil); err == nil {
		t.Fatal("a line break must be refused for cmd")
	}
	if _, err := Prelude("cmd", nil, []string{"a&b"}); err == nil {
		t.Fatal("an argument with & must be refused for cmd")
	}
}

func TestPreludeRefusesBadNamesAndInterpreters(t *testing.T) {
	if _, err := Prelude("bash", []Var{{"ARB_VAR_X;id", "1"}}, nil); err == nil {
		t.Fatal("a bad variable name must be refused")
	}
	if _, err := Prelude("perl", nil, nil); err == nil {
		t.Fatal("an unknown interpreter must be refused")
	}
}

func TestEncodeCommandIsUTF16LE(t *testing.T) {
	raw, err := base64.StdEncoding.DecodeString(EncodeCommand("exit 0 ✓"))
	if err != nil {
		t.Fatal(err)
	}
	units := make([]uint16, len(raw)/2)
	for i := range units {
		units[i] = binary.LittleEndian.Uint16(raw[2*i:])
	}
	if got := string(utf16.Decode(units)); got != "exit 0 ✓" {
		t.Fatalf("decoded %q", got)
	}
}

func TestPowerShellPayloadCarriesScriptAndArgs(t *testing.T) {
	remote, err := ForSSH("pwsh", "Write-Output $env:ARB_TARGET", []Var{{"ARB_TARGET", "x'y"}}, []string{"a b"})
	if err != nil {
		t.Fatal(err)
	}
	if strings.ContainsAny(remote.Command, "'\"$;&|") {
		t.Fatalf("the command line must be fixed and unquoted: %q", remote.Command)
	}
	raw, err := base64.StdEncoding.DecodeString(string(remote.Stdin))
	if err != nil {
		t.Fatal(err)
	}
	var p struct {
		S string   `json:"s"`
		A []string `json:"a"`
	}
	if err := json.Unmarshal(raw, &p); err != nil {
		t.Fatal(err)
	}
	if p.S != "$env:ARB_TARGET = 'x''y'\nWrite-Output $env:ARB_TARGET" || !reflect.DeepEqual(p.A, []string{"a b"}) {
		t.Fatalf("payload = %+v", p)
	}
}

// runRemote runs what ForSSH builds through `sh -c`, as sshd would, and returns standard output.
func runRemote(t *testing.T, interpreter, body string, vars []Var, args []string) string {
	t.Helper()
	if _, err := exec.LookPath(interpreter); err != nil {
		t.Skipf("%s isn't installed", interpreter)
	}
	remote, err := ForSSH(interpreter, body, vars, args)
	if err != nil {
		t.Fatal(err)
	}
	cmd := exec.Command("sh", "-c", remote.Command)
	cmd.Stdin = bytes.NewReader(remote.Stdin)
	var stdout, stderr bytes.Buffer
	cmd.Stdout, cmd.Stderr = &stdout, &stderr
	if err := cmd.Run(); err != nil {
		t.Fatalf("%s: %v\n%s", interpreter, err, stderr.String())
	}
	return stdout.String()
}

func TestPOSIXAndPythonRoundTrip(t *testing.T) {
	vars := make([]Var, len(tricky))
	for i, v := range tricky {
		vars[i] = Var{"ARB_VAR_V" + string(rune('A'+i)), v}
	}
	bodies := map[string]string{
		"bash":    "for n in $(compgen -e | grep '^ARB_VAR_V' | sort); do printf '%s\\0' \"${!n}\"; done; for a in \"$@\"; do printf '%s\\0' \"$a\"; done\n",
		"sh":      "for n in $(env | sed -n 's/^\\(ARB_VAR_V[A-Z]*\\)=.*/\\1/p' | sort); do eval \"printf '%s\\\\0' \\\"\\$$n\\\"\"; done; for a in \"$@\"; do printf '%s\\0' \"$a\"; done\n",
		"python3": "import os, sys\nfor n in sorted(k for k in os.environ if k.startswith('ARB_VAR_V')):\n    sys.stdout.write(os.environ[n] + '\\0')\nfor a in sys.argv[1:]:\n    sys.stdout.write(a + '\\0')\n",
	}
	args := []string{"it's", "two words", "$(id)", ""}
	for interpreter, body := range bodies {
		t.Run(interpreter, func(t *testing.T) {
			got := strings.Split(runRemote(t, interpreter, body, vars, args), "\x00")
			want := append(append([]string{}, tricky...), args...)
			if interpreter == "sh" {
				// The sh body finds names with `env`, which splits a value holding a line break.
				want = nil
				for _, v := range tricky {
					if !strings.Contains(v, "\n") {
						want = append(want, v)
					}
				}
				want = append(want, args...)
				got = filterNewlineValues(got, tricky)
			}
			got = got[:len(got)-1] // the text ends with a NUL
			if !reflect.DeepEqual(got, want) {
				t.Fatalf("got  %q\nwant %q", got, want)
			}
		})
	}
}

func filterNewlineValues(got, values []string) []string {
	var out []string
	for _, g := range got {
		if strings.Contains(g, "\n") {
			continue
		}
		out = append(out, g)
	}
	return out
}

func TestScriptReadingStdinGetsEOFNotItsOwnText(t *testing.T) {
	out := runRemote(t, "bash", "cat\necho done\n", nil, nil)
	if out != "done\n" {
		t.Fatalf("output %q: the script read its own text", out)
	}
}

func TestExitCodeComesThrough(t *testing.T) {
	if _, err := exec.LookPath("bash"); err != nil {
		t.Skip("bash isn't installed")
	}
	remote, _ := ForSSH("bash", "exit 3\n", nil, nil)
	cmd := exec.Command("sh", "-c", remote.Command)
	cmd.Stdin = bytes.NewReader(remote.Stdin)
	err := cmd.Run()
	if exit, ok := err.(*exec.ExitError); !ok || exit.ExitCode() != 3 {
		t.Fatalf("err = %v, want exit status 3", err)
	}
}

// psRoundTripBody writes every ARB_VAR_V* value, then the argument count and every argument, as UTF-8
// with a NUL after each, so values with line breaks and any characters can be compared exactly.
const psRoundTripBody = "$out = [Console]::OpenStandardOutput()\n" +
	"function W($s) { $b = [Text.Encoding]::UTF8.GetBytes([string]$s + [char]0); $out.Write($b, 0, $b.Length) }\n" +
	"Get-ChildItem env: | Where-Object Name -clike 'ARB_VAR_V*' | Sort-Object Name | ForEach-Object { W $_.Value }\n" +
	"W ('#args=' + $args.Count)\n" +
	"foreach ($a in $args) { W $a }\n$out.Flush()\n"

// psArgs are arguments PowerShell could mistake for something else.
var psArgs = []string{"it's", "two words", "$(id)", "", "‘smart’", "-Force", "--"}

// psRoundTripWant is what psRoundTripBody prints for the tricky values and psArgs on Linux, where an
// empty value stays set (on Windows, setting a variable to an empty string removes it; see
// windows_host_test.go).
func psRoundTripWant() []string {
	want := append(append([]string{}, tricky...), "#args=7")
	return append(want, psArgs...)
}

func trickyVars() []Var {
	vars := make([]Var, len(tricky))
	for i, v := range tricky {
		vars[i] = Var{"ARB_VAR_V" + string(rune('A'+i)), v}
	}
	return vars
}

func TestPowerShellRoundTrip(t *testing.T) {
	for _, interpreter := range []string{"pwsh", "powershell"} {
		t.Run(interpreter, func(t *testing.T) {
			got := strings.Split(runRemote(t, interpreter, psRoundTripBody, trickyVars(), psArgs), "\x00")
			got = got[:len(got)-1]
			if want := psRoundTripWant(); !reflect.DeepEqual(got, want) {
				t.Fatalf("got  %q\nwant %q", got, want)
			}
		})
	}
}

func TestPowerShellEmptyVariablesUseTheSameCommand(t *testing.T) {
	plain, err := ForSSH("pwsh", "exit 0", nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	empty, err := ForSSH("pwsh", "exit 7", Env("", 9, map[string]string{"team": ""}), nil)
	if err != nil {
		t.Fatal(err)
	}
	if empty.Command != plain.Command || len(empty.Command) >= 8191 {
		t.Fatal("pwsh must use one fixed command that fits in cmd.exe")
	}
	if _, err := ForSSH("pwsh", "", []Var{{"bad name", ""}}, nil); err == nil {
		t.Fatal("an empty value must not bypass variable name validation")
	}
}

func TestPowerShellEmptyVariablesAndExitCode(t *testing.T) {
	if _, err := exec.LookPath("pwsh"); err != nil {
		t.Skip("pwsh isn't installed")
	}
	t.Setenv("ARB_VAR_TEAM", "previous")
	body := "# " + strings.Repeat("x", 40000) + `
if ($null -eq $env:ARB_VAR_TEAM -or $env:ARB_VAR_TEAM.Length -ne 0) { exit 1 }
if ($null -eq $env:ARB_TARGET -or $env:ARB_TARGET.Length -ne 0) { exit 2 }
if ($env:ARB_COMPETITOR_ID -ne '9') { exit 3 }
[Console]::Write($args[0])
[Console]::Error.Write('diagnostic')
exit 7`
	remote, err := ForSSH("pwsh", body, Env("", 9, map[string]string{"team": ""}), []string{"two words"})
	if err != nil {
		t.Fatal(err)
	}
	cmd := exec.Command("sh", "-c", remote.Command)
	cmd.Stdin = bytes.NewReader(remote.Stdin)
	var stderr bytes.Buffer
	cmd.Stderr = &stderr
	out, err := cmd.Output()
	if cmd.ProcessState == nil || cmd.ProcessState.ExitCode() != 7 || string(out) != "two words" || stderr.String() != "diagnostic" {
		t.Fatalf("pwsh: %v, stdout %q, stderr %q", err, out, stderr.String())
	}
}

func TestPowerShellLongScriptRuns(t *testing.T) {
	// Over SSH, Windows PowerShell hung reading more than about 4 KB of standard input with [Console]::In.
	out := runRemote(t, "pwsh", "# "+strings.Repeat("x", 40000)+"\n'long ok'\n", nil, nil)
	if strings.TrimSpace(out) != "long ok" {
		t.Fatalf("got %q", out)
	}
}

func TestPowerShellExitCodes(t *testing.T) {
	if _, err := exec.LookPath("pwsh"); err != nil {
		t.Skip("pwsh isn't installed")
	}
	for body, want := range map[string]int{"exit 3": 3, "sh -c 'exit 4'": 4, "Write-Output ok": 0, "throw 'boom'": 1} {
		remote, err := ForSSH("pwsh", body, nil, nil)
		if err != nil {
			t.Fatal(err)
		}
		cmd := exec.Command("sh", "-c", remote.Command)
		cmd.Stdin = bytes.NewReader(remote.Stdin)
		var stderr bytes.Buffer
		cmd.Stderr = &stderr
		_ = cmd.Run()
		if got := cmd.ProcessState.ExitCode(); got != want {
			t.Errorf("%q: exit %d, want %d", body, got, want)
		}
		if body != "throw 'boom'" && stderr.Len() > 0 {
			t.Errorf("%q: unexpected standard error %q", body, stderr.String())
		}
	}
}
