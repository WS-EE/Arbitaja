// Package script turns a check's script, variables and arguments into what runs on a host (spec 0023).
//
// Over ssh, servers usually refuse environment variables from clients, so the variables go at the top of the
// script, quoted by one function per interpreter. The command line sent to the server is always a fixed
// string: the script, the values and the arguments travel on standard input, never on a command line.
package script

import (
	"encoding/base64"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"regexp"
	"sort"
	"strings"
	"unicode/utf16"
)

// Interpreters lists the interpreters a script may name.
var Interpreters = []string{"bash", "sh", "python3", "powershell", "cmd", "pwsh"}

// Known reports whether interpreter is one the agent can run.
func Known(interpreter string) bool {
	for _, name := range Interpreters {
		if name == interpreter {
			return true
		}
	}
	return false
}

// Var is one environment variable for a script.
type Var struct {
	Name, Value string
}

// Env builds the variables a script gets: ARB_TARGET, ARB_COMPETITOR_ID and ARB_VAR_<NAME> for each
// competitor variable, sorted so a script always sees them in the same order. Never names or emails.
// A local check without a target host gets ARB_TARGET set but empty, so scripts under set -u still run.
func Env(target string, competitorID int, variables map[string]string) []Var {
	vars := []Var{{"ARB_TARGET", target}, {"ARB_COMPETITOR_ID", fmt.Sprint(competitorID)}}
	names := make([]string, 0, len(variables))
	for name := range variables {
		names = append(names, name)
	}
	sort.Strings(names)
	for _, name := range names {
		vars = append(vars, Var{"ARB_VAR_" + strings.ToUpper(name), variables[name]})
	}
	return vars
}

var varName = regexp.MustCompile(`^[A-Z_][A-Z0-9_]*$`)

// SplitArgs splits a check's arguments into words like a POSIX shell, without expanding anything:
// whitespace separates words, single quotes keep everything, double quotes keep everything but \" and \\.
func SplitArgs(args string) ([]string, error) {
	var words []string
	var word strings.Builder
	inWord := false
	quote := rune(0)
	escaped := false
	for _, r := range args {
		switch {
		case escaped:
			if quote == '"' && r != '"' && r != '\\' {
				word.WriteRune('\\')
			}
			word.WriteRune(r)
			escaped = false
		case quote == '\'':
			if r == '\'' {
				quote = 0
			} else {
				word.WriteRune(r)
			}
		case quote == '"':
			if r == '"' {
				quote = 0
			} else if r == '\\' {
				escaped = true
			} else {
				word.WriteRune(r)
			}
		case r == '\'' || r == '"':
			quote = r
			inWord = true
		case r == '\\':
			escaped = true
			inWord = true
		case r == ' ' || r == '\t' || r == '\n' || r == '\r':
			if inWord {
				words = append(words, word.String())
				word.Reset()
				inWord = false
			}
		default:
			word.WriteRune(r)
			inWord = true
		}
	}
	if quote != 0 || escaped {
		return nil, fmt.Errorf("the arguments have an unclosed quote or a trailing backslash")
	}
	if inWord {
		words = append(words, word.String())
	}
	return words, nil
}

// QuotePOSIX quotes a value for bash and sh: single quotes, with each ' written as '\”.
func QuotePOSIX(value string) string {
	return "'" + strings.ReplaceAll(value, "'", `'\''`) + "'"
}

// QuotePowerShell quotes a value for PowerShell: single quotes, doubling every character PowerShell reads
// as a single quote (it also takes the typographic ones).
func QuotePowerShell(value string) string {
	var b strings.Builder
	b.WriteByte('\'')
	for _, r := range value {
		switch r {
		case '\'', '‘', '’', '‚', '‛':
			b.WriteRune(r)
		}
		b.WriteRune(r)
	}
	b.WriteByte('\'')
	return b.String()
}

// quotePython quotes a value as a Python 3 string literal: a JSON string is one.
func quotePython(value string) string {
	out, _ := json.Marshal(value)
	return string(out)
}

var cmdPlainArg = regexp.MustCompile(`^[A-Za-z0-9_.:/=,@+\-]+$`)

// cmdSet writes `@set "NAME=value"` for a batch file. Inside the quotes cmd only expands %, which is
// doubled. A double quote, a line break or a NUL would end the quoting, so such a value is refused.
func cmdSet(v Var) (string, error) {
	if strings.ContainsAny(v.Value, "\"\r\n\x00") {
		return "", fmt.Errorf("%s holds a double quote or a line break, which a cmd script can't receive safely", v.Name)
	}
	return `@set "` + v.Name + "=" + strings.ReplaceAll(v.Value, "%", "%%") + `"`, nil
}

// Prelude returns the lines that go above the script body over ssh: the variables and, for bash, sh and
// python3, the arguments. PowerShell and cmd get their arguments from the bootstrap instead.
func Prelude(interpreter string, vars []Var, args []string) (string, error) {
	for _, v := range vars {
		if !varName.MatchString(v.Name) {
			return "", fmt.Errorf("invalid variable name %q", v.Name)
		}
	}
	var b strings.Builder
	switch interpreter {
	case "bash", "sh":
		for _, v := range vars {
			fmt.Fprintf(&b, "export %s=%s\n", v.Name, QuotePOSIX(v.Value))
		}
		if len(args) > 0 {
			b.WriteString("set --")
			for _, a := range args {
				b.WriteString(" " + QuotePOSIX(a))
			}
			b.WriteString("\n")
		}
	case "python3":
		b.WriteString("import os as _arb_os, sys as _arb_sys\n")
		for _, v := range vars {
			fmt.Fprintf(&b, "_arb_os.environ[%s] = %s\n", quotePython(v.Name), quotePython(v.Value))
		}
		quoted := make([]string, len(args))
		for i, a := range args {
			quoted[i] = quotePython(a)
		}
		fmt.Fprintf(&b, "_arb_sys.argv[1:] = [%s]\n", strings.Join(quoted, ", "))
		b.WriteString("del _arb_os, _arb_sys\n")
	case "powershell", "pwsh":
		for _, v := range vars {
			if interpreter == "pwsh" && v.Value == "" {
				continue // pwshBootstrap sets these before running the script.
			}
			fmt.Fprintf(&b, "$env:%s = %s\n", v.Name, QuotePowerShell(v.Value))
		}
	case "cmd":
		b.WriteString("@setlocal DisableDelayedExpansion\r\n")
		for _, v := range vars {
			line, err := cmdSet(v)
			if err != nil {
				return "", err
			}
			b.WriteString(line + "\r\n")
		}
		for _, a := range args {
			if !cmdPlainArg.MatchString(a) {
				return "", fmt.Errorf("the argument %q has characters a cmd script can't receive safely; use letters, digits and _ . : / = , @ + -", a)
			}
		}
	default:
		return "", fmt.Errorf("unknown interpreter %q", interpreter)
	}
	return b.String(), nil
}

// Remote is what to run over ssh: a fixed command line, and the bytes for its standard input.
type Remote struct {
	Command string
	Stdin   []byte
}

// PowerShell reads {"s": script, "a": [args], "e": [names of variables with empty values]} from standard
// input. The exit code is the script's `exit N`, else that of its last native command, else 0.
// An error that stops the script gives exit code 1.
//
// Checked on Windows Server 2022 (Windows PowerShell 5.1) and with PowerShell 7:
//   - Standard input is read through $input: Windows PowerShell's [Console]::In.ReadToEnd() hangs on more
//     than about 4 KB from sshd, so bigger checks timed out.
//   - The arguments are splatted from a variable: `@(...)` passes the whole array as one argument.
//   - Progress is off: module auto-loading otherwise writes CLIXML progress records to standard error.
const psRead = `$ProgressPreference = 'SilentlyContinue'
$ErrorActionPreference = 'Stop'
$data = @($input) -join ''
$p = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($data)) | ConvertFrom-Json
`

const psRun = `$ErrorActionPreference = 'Continue'
$global:LASTEXITCODE = $null
$arbitajaArgs = @($p.a)
try { & ([scriptblock]::Create($p.s)) @arbitajaArgs } catch { [Console]::Error.WriteLine($_.ToString()); exit 1 }
if ($null -ne $global:LASTEXITCODE) { exit $global:LASTEXITCODE }
exit 0`

// On Linux, older PowerShell versions remove a variable when assigned an empty string.
// If this happens, let a child inherit the empty values. Its fixed bootstrap only reads
// and runs the original payload, so it cannot start another child.
var pwshBootstrap = psRead + `if ($p.e) {
    foreach ($name in $p.e) { [Environment]::SetEnvironmentVariable($name, '') }
    if ($IsLinux -and $null -eq [Environment]::GetEnvironmentVariable($p.e[0])) {
        $start = [Diagnostics.ProcessStartInfo]::new("$PSHOME/pwsh", '-NoProfile -NonInteractive -EncodedCommand ` + EncodeCommand(psRead+psRun) + `')
        $start.UseShellExecute = $false
        $start.RedirectStandardInput = $true
        foreach ($name in $p.e) { $start.Environment[$name] = '' }
        $child = [Diagnostics.Process]::Start($start)
        $child.StandardInput.WriteLine($data)
        $child.StandardInput.Close()
        $child.WaitForExit()
        exit $child.ExitCode
    }
}
` + psRun

// cmdBootstrap writes the script to a temporary .cmd file, runs it with the arguments, deletes it, and
// exits with its exit code. cmd reads batch files in the OEM code page, so it is written in that. Each
// argument is passed in double quotes, because cmd splits unquoted ones at = and , (the script reads
// them with %~1); cmdPlainArg keeps quotes and spaces out of them. It runs under Windows PowerShell 5.1,
// which passes such an argument through as written.
const cmdBootstrap = `$ProgressPreference = 'SilentlyContinue'
$ErrorActionPreference = 'Stop'
$p = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String((@($input) -join ''))) | ConvertFrom-Json
$f = Join-Path ([IO.Path]::GetTempPath()) ('arbitaja-' + [Guid]::NewGuid().ToString('N') + '.cmd')
$enc = [Text.Encoding]::GetEncoding([Globalization.CultureInfo]::CurrentCulture.TextInfo.OEMCodePage)
[IO.File]::WriteAllText($f, $p.s, $enc)
$ErrorActionPreference = 'Continue'
$arbitajaArgs = @($p.a | ForEach-Object { '"' + $_ + '"' })
try { & $env:ComSpec /D /Q /C $f @arbitajaArgs; $code = $LASTEXITCODE } finally { Remove-Item -LiteralPath $f -Force -ErrorAction SilentlyContinue }
exit $code`

// EncodeCommand encodes a PowerShell script for -EncodedCommand: base64 of UTF-16LE.
func EncodeCommand(script string) string {
	units := utf16.Encode([]rune(script))
	buf := make([]byte, 2*len(units))
	for i, u := range units {
		binary.LittleEndian.PutUint16(buf[2*i:], u)
	}
	return base64.StdEncoding.EncodeToString(buf)
}

// ForSSH builds what runs on a target over ssh. The command line is the same for every run of an
// interpreter; the script with its prelude, and the arguments, go on standard input. The POSIX shells and
// python read the whole script before running it, so a script reading standard input gets end-of-file
// instead of the rest of its own text, and a half-sent script never runs.
func ForSSH(interpreter, body string, vars []Var, args []string) (Remote, error) {
	prelude, err := Prelude(interpreter, vars, args)
	if err != nil {
		return Remote{}, err
	}
	full := prelude + body
	switch interpreter {
	case "bash":
		return Remote{`bash -c 'eval "$(cat)"' arbitaja-check`, []byte(full)}, nil
	case "sh":
		return Remote{`sh -c 'eval "$(cat)"' arbitaja-check`, []byte(full)}, nil
	case "python3":
		return Remote{`python3 -c 'import sys; exec(compile(sys.stdin.read(), "check", "exec"))'`, []byte(full)}, nil
	case "powershell":
		return Remote{"powershell -NoProfile -NonInteractive -EncodedCommand " + EncodeCommand(psRead+psRun), payload(full, args)}, nil
	case "pwsh":
		var empty []string
		for _, v := range vars {
			if v.Value == "" {
				empty = append(empty, v.Name)
			}
		}
		return Remote{"pwsh -NoProfile -NonInteractive -EncodedCommand " + EncodeCommand(pwshBootstrap), payload(full, args, empty...)}, nil
	case "cmd":
		return Remote{"powershell -NoProfile -NonInteractive -EncodedCommand " + EncodeCommand(cmdBootstrap), payload(full, args)}, nil
	}
	return Remote{}, fmt.Errorf("unknown interpreter %q", interpreter)
}

func payload(script string, args []string, empty ...string) []byte {
	if args == nil {
		args = []string{}
	}
	raw, _ := json.Marshal(struct {
		S string   `json:"s"`
		A []string `json:"a"`
		E []string `json:"e,omitempty"`
	}{script, args, empty})
	return []byte(base64.StdEncoding.EncodeToString(raw))
}

// LocalFile says how to run a script file on the agent host: the file extension, and the arguments that
// go before the file name. Variables are passed in the environment there, so no prelude is needed.
func LocalFile(interpreter string) (ext string, before []string, err error) {
	switch interpreter {
	case "bash", "sh":
		return ".sh", nil, nil
	case "python3":
		return ".py", nil, nil
	case "powershell", "pwsh":
		return ".ps1", []string{"-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File"}, nil
	case "cmd":
		return ".cmd", []string{"/D", "/Q", "/C"}, nil
	}
	return "", nil, fmt.Errorf("unknown interpreter %q", interpreter)
}
