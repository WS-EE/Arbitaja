package match

import (
	"strings"
	"testing"
)

func TestContainsAcrossWrites(t *testing.T) {
	const stdout = "abababababäöü-last"
	for _, expected := range []string{"", "a", "abababäö", "äöü-last", "äü", stdout, stdout + "?"} {
		for size := 1; size <= len(stdout); size++ {
			search := NewSearch(expected)
			for i := 0; i < len(stdout); i += size {
				search.Observe([]byte(stdout[i:min(i+size, len(stdout))]))
			}
			if search.Found() != strings.Contains(stdout, expected) {
				t.Errorf("wrong result for %q with writes of %d bytes", expected, size)
			}
		}
	}
}

func TestPasses(t *testing.T) {
	cases := []struct {
		name, rule string
		exit       int
		stdout     string
		expected   string
		pattern    string
		want       bool
	}{
		{"exit 0 passes", "exit_code", 0, "", "", "", true},
		{"exit 1 fails", "exit_code", 1, "ok", "", "", false},
		{"exact trims the output", "exact", 1, "  team7.ws.ee\n", "team7.ws.ee", "", true},
		{"exact is case-sensitive", "exact", 0, "Team7.ws.ee", "team7.ws.ee", "", false},
		{"contains anywhere", "contains", 0, "a\nHTTP/1.1 200 OK\nb", "200 OK", "", true},
		{"contains misses", "contains", 0, "HTTP/1.1 404", "200 OK", "", false},
		{"wildcard matches the trimmed output", "wildcard", 0, "nginx/1.27.1\n", "", `(?s)^nginx/.*$`, true},
		{"wildcard is anchored", "wildcard", 0, "server nginx/1.27", "", `(?s)^nginx/.*$`, false},
		{"regex anywhere", "regex", 0, "inet 10.0.7.10/24", "", `10\.0\.7\.\d+`, true},
		{"regex anchored", "regex", 0, "x\nok\n", "", `^ok$`, false},
		{"regex $ matches before the final line break", "regex", 0, "ok\r\n", "", `^ok$`, true},
		{"regex multi-line flag", "regex", 0, "x\nok\n", "", `(?m)^ok$`, true},
		{"regex case-insensitive flag", "regex", 0, "OK", "", `(?i)^ok$`, true},
		{"filled value matches literally", "regex", 0, "team7xws.ee", "", `team7\.ws\.ee`, false},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			got, err := Passes(c.rule, c.exit, c.stdout, c.expected, c.pattern)
			if err != nil {
				t.Fatal(err)
			}
			if got != c.want {
				t.Fatalf("Passes = %v, want %v", got, c.want)
			}
		})
	}
}

func TestPassesCannotJudge(t *testing.T) {
	if _, err := Passes("glob", 0, "", "", ""); err == nil {
		t.Fatal("an unknown rule must be an error")
	}
	if _, err := Passes("regex", 0, "", "", `(?<=a)b`); err == nil {
		t.Fatal("a lookbehind isn't RE2 and must be an error")
	}
	if _, err := Passes("wildcard", 0, "", "", ""); err == nil {
		t.Fatal("a missing pattern must be an error")
	}
}
