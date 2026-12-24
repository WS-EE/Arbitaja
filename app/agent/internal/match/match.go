// Package match decides whether a check passed, by the check's match rule (spec 0023).
//
// Arbitaja fills the placeholders and, for wildcard and regex, builds the RE2 pattern, so the agent never
// escapes anything. Go's regexp is RE2 and runs in linear time, so no pattern can hang the agent.
package match

import (
	"bytes"
	"fmt"
	"regexp"
	"strings"
	"sync"
)

// Rules lists the match rules the agent knows.
var Rules = []string{"exit_code", "exact", "contains", "wildcard", "regex"}

var compiled sync.Map // pattern -> *regexp.Regexp

// Search finds a literal across stdout writes without keeping the whole stream.
type Search struct {
	text  []byte
	buf   []byte
	found bool
}

func NewSearch(text string) *Search {
	return &Search{text: []byte(text), found: text == ""}
}

// Observe waits for at least two lengths of text between searches so a long literal
// and short writes do not cause repeated searches over the same bytes.
func (s *Search) Observe(chunk []byte) {
	if s.found {
		return
	}
	s.buf = append(s.buf, chunk...)
	if len(s.buf) < 2*len(s.text) {
		return
	}
	s.found = bytes.Contains(s.buf, s.text)
	// Only the last len(text)-1 bytes can start a match that ends in a later write.
	n := len(s.text) - 1
	copy(s.buf, s.buf[len(s.buf)-n:])
	s.buf = s.buf[:n]
}

func (s *Search) Found() bool {
	return s.found || bytes.Contains(s.buf, s.text)
}

// Passes reports whether a run passes. exact and wildcard compare the trimmed output; regex searches the
// output without its final line breaks; contains searches it as it is. expected is the filled-in expected output, pattern the RE2 pattern
// Arbitaja built for wildcard and regex. An error means the check can't be judged (an unknown rule or a
// pattern that doesn't compile), which the agent reports as the outcome "error".
func Passes(rule string, exitCode int, stdout, expected, pattern string) (bool, error) {
	switch rule {
	case "exit_code":
		return exitCode == 0, nil
	case "exact":
		return strings.TrimSpace(stdout) == expected, nil
	case "contains":
		return strings.Contains(stdout, expected), nil
	case "wildcard":
		re, err := compile(pattern)
		if err != nil {
			return false, err
		}
		return re.MatchString(strings.TrimSpace(stdout)), nil
	case "regex":
		re, err := compile(pattern)
		if err != nil {
			return false, err
		}
		// RE2's $ matches only at the very end, so `^ok$` would miss "ok\n" from echo: final line breaks go.
		return re.MatchString(strings.TrimRight(stdout, "\r\n")), nil
	default:
		return false, fmt.Errorf("unknown match rule %q", rule)
	}
}

func compile(pattern string) (*regexp.Regexp, error) {
	if pattern == "" {
		return nil, fmt.Errorf("the check has no pattern")
	}
	if re, ok := compiled.Load(pattern); ok {
		return re.(*regexp.Regexp), nil
	}
	re, err := regexp.Compile(pattern)
	if err != nil {
		return nil, fmt.Errorf("the pattern doesn't compile: %w", err)
	}
	compiled.Store(pattern, re)
	return re, nil
}
