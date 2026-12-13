package transport

import (
	"bytes"
	"crypto/hmac"
	"crypto/sha1"
	"encoding/base64"
	"fmt"
	"net"
	"os"
	"strings"
	"sync"

	"golang.org/x/crypto/ssh"
)

// HostKeys checks SSH host keys against an OpenSSH known_hosts file, for targets and jump hosts alike.
//
// Competitors' networks may overlap: two competitors' machines can both be 10.0.0.10, reached through
// their own jump hosts, with different host keys. A line for "jump-7.ws.ee/10.0.0.10" names a target as
// reached through that jump host; when such lines exist for a target, only they count. Otherwise the plain
// name counts, as in OpenSSH. Patterns (*, ?, !), hashed names, [host]:port and @revoked are supported;
// @cert-authority lines are ignored.
//
// The Policy decides what an unknown host gets (decisions/0029.*): Strict refuses it, AcceptNew trusts its
// first key and remembers it (scoped by the jump host), Off checks nothing. A changed or revoked key is
// refused under Strict and AcceptNew alike.
type HostKeys struct {
	Policy Policy
	// Path is the known_hosts file that AcceptNew appends learned keys to; empty keeps them in memory.
	Path string
	// Warn reports a key that couldn't be saved; nil logs nothing.
	Warn func(msg string, args ...any)

	mu       sync.Mutex
	entries  []hostEntry
	saveFail bool
}

// Policy is the host key checking mode.
type Policy string

const (
	// Strict refuses hosts that aren't in known_hosts.
	Strict Policy = "strict"
	// AcceptNew trusts the first key of an unknown host and remembers it; a changed key is refused.
	AcceptNew Policy = "accept-new"
	// Off accepts any host key.
	Off Policy = "off"
)

type hostEntry struct {
	patterns []string
	key      ssh.PublicKey
	revoked  bool
}

// LoadHostKeys reads a known_hosts file. Under AcceptNew a missing file is fine: it is created when the
// first key is learned.
func LoadHostKeys(path string, policy Policy) (*HostKeys, error) {
	data, err := os.ReadFile(path)
	if err != nil && !(os.IsNotExist(err) && policy != Strict) {
		return nil, fmt.Errorf("reading known_hosts: %w", err)
	}
	h, err := ParseHostKeys(data)
	if err != nil {
		return nil, err
	}
	h.Policy, h.Path = policy, path
	return h, nil
}

// ParseHostKeys parses known_hosts content.
func ParseHostKeys(data []byte) (*HostKeys, error) {
	h := &HostKeys{Policy: Strict}
	rest := data
	for len(bytes.TrimSpace(rest)) > 0 {
		marker, hosts, key, _, next, err := ssh.ParseKnownHosts(rest)
		if err != nil {
			return nil, fmt.Errorf("known_hosts: %w", err)
		}
		rest = next
		if marker == "cert-authority" {
			continue
		}
		h.entries = append(h.entries, hostEntry{patterns: hosts, key: key, revoked: marker == "revoked"})
	}
	return h, nil
}

// KnownName is the known_hosts name of an address: the host for port 22, else [host]:port.
func KnownName(address string) string {
	host, port, err := net.SplitHostPort(address)
	if err != nil {
		return address
	}
	if port == "22" {
		return host
	}
	return "[" + host + "]:" + port
}

// Callback returns the host key check for a connection. via is the jump host's address when the target is
// reached through one, else empty.
func (h *HostKeys) Callback(via string) ssh.HostKeyCallback {
	return func(hostname string, _ net.Addr, key ssh.PublicKey) error {
		if h.Policy == Off {
			return nil
		}
		// One check at a time, so two first connections to the same host learn one key, not two.
		h.mu.Lock()
		defer h.mu.Unlock()
		name := KnownName(hostname)
		var candidates []hostEntry
		if via != "" {
			candidates = h.matching(KnownName(via) + "/" + name)
		}
		if len(candidates) == 0 {
			candidates = h.matching(name)
		}
		marshaled := key.Marshal()
		for _, e := range candidates {
			if e.revoked && bytes.Equal(e.key.Marshal(), marshaled) {
				return fmt.Errorf("the host key of %s is revoked in known_hosts", name)
			}
		}
		if len(candidates) == 0 && h.Policy == AcceptNew {
			h.learn(name, via, key)
			return nil
		}
		if len(candidates) == 0 {
			return fmt.Errorf("%s isn't in known_hosts (its %s key is %s)", label(name, via), key.Type(), ssh.FingerprintSHA256(key))
		}
		for _, e := range candidates {
			if !e.revoked && bytes.Equal(e.key.Marshal(), marshaled) {
				return nil
			}
		}
		return fmt.Errorf("the host key of %s doesn't match known_hosts (got %s %s)", label(name, via), key.Type(), ssh.FingerprintSHA256(key))
	}
}

// learn trusts a new host's key: in memory, and appended to the known_hosts file when there is one. A target
// reached through a jump host is remembered under "jump/target", so overlapping networks stay apart.
func (h *HostKeys) learn(name, via string, key ssh.PublicKey) {
	scoped := name
	if via != "" {
		scoped = KnownName(via) + "/" + name
	}
	h.entries = append(h.entries, hostEntry{patterns: []string{scoped}, key: key})
	if h.Path == "" {
		return
	}
	line := scoped + " " + strings.TrimSpace(string(ssh.MarshalAuthorizedKey(key))) + "\n"
	f, err := os.OpenFile(h.Path, os.O_APPEND|os.O_CREATE|os.O_WRONLY, 0o600)
	if err == nil {
		_, err = f.WriteString(line)
		if cerr := f.Close(); err == nil {
			err = cerr
		}
	}
	if err != nil && !h.saveFail && h.Warn != nil {
		h.saveFail = true
		h.Warn("learned host keys are kept in memory only: known_hosts can't be written", "path", h.Path, "error", err)
	}
}

// Algorithms lists the host key algorithms to ask a host for: those of the keys known_hosts holds for it,
// as OpenSSH does. Otherwise a server offering several keys could answer with one that isn't listed, and
// the check would fail although the host is known. Empty (Go's default list) when no key is known or under Off.
func (h *HostKeys) Algorithms(address, via string) []string {
	if h.Policy == Off {
		return nil
	}
	h.mu.Lock()
	defer h.mu.Unlock()
	name := KnownName(address)
	var candidates []hostEntry
	if via != "" {
		candidates = h.matching(KnownName(via) + "/" + name)
	}
	if len(candidates) == 0 {
		candidates = h.matching(name)
	}
	seen := map[string]bool{}
	var algorithms []string
	add := func(names ...string) {
		for _, n := range names {
			if !seen[n] {
				seen[n] = true
				algorithms = append(algorithms, n)
			}
		}
	}
	for _, e := range candidates {
		if e.revoked {
			continue
		}
		if e.key.Type() == ssh.KeyAlgoRSA {
			add(ssh.KeyAlgoRSASHA512, ssh.KeyAlgoRSASHA256, ssh.KeyAlgoRSA)
		} else {
			add(e.key.Type())
		}
	}
	return algorithms
}

func label(name, via string) string {
	if via == "" {
		return name
	}
	return name + " (through " + KnownName(via) + ")"
}

func (h *HostKeys) matching(name string) []hostEntry {
	var out []hostEntry
	for _, e := range h.entries {
		if entryMatches(e.patterns, name) {
			out = append(out, e)
		}
	}
	return out
}

// entryMatches applies OpenSSH's rule: some pattern matches and no negated pattern does.
func entryMatches(patterns []string, name string) bool {
	matched := false
	for _, p := range patterns {
		if strings.HasPrefix(p, "|1|") {
			if hashedMatches(p, name) {
				matched = true
			}
			continue
		}
		negated := strings.HasPrefix(p, "!")
		if negated {
			p = p[1:]
		}
		if wildcardMatch(strings.ToLower(p), strings.ToLower(name)) {
			if negated {
				return false
			}
			matched = true
		}
	}
	return matched
}

// hashedMatches checks a |1|salt|hash name: HMAC-SHA1 of the name keyed with the salt.
func hashedMatches(pattern, name string) bool {
	parts := strings.Split(pattern, "|")
	if len(parts) != 4 {
		return false
	}
	salt, err1 := base64.StdEncoding.DecodeString(parts[2])
	want, err2 := base64.StdEncoding.DecodeString(parts[3])
	if err1 != nil || err2 != nil {
		return false
	}
	mac := hmac.New(sha1.New, salt)
	mac.Write([]byte(name))
	return hmac.Equal(mac.Sum(nil), want)
}

// wildcardMatch matches * (any text) and ? (one character).
func wildcardMatch(pattern, s string) bool {
	if pattern == "" {
		return s == ""
	}
	switch pattern[0] {
	case '*':
		for i := 0; i <= len(s); i++ {
			if wildcardMatch(pattern[1:], s[i:]) {
				return true
			}
		}
		return false
	case '?':
		return s != "" && wildcardMatch(pattern[1:], s[1:])
	default:
		return s != "" && s[0] == pattern[0] && wildcardMatch(pattern[1:], s[1:])
	}
}
