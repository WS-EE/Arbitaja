package transport

import (
	"bytes"
	"crypto/hmac"
	"crypto/sha1"
	"encoding/base64"
	"fmt"
	"net"
	"os"
	"slices"
	"strings"
	"sync"
	"time"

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
	// Owner, when set, is the uid and gid a newly created Path gets (the built-in agent, spec 0042: the
	// backend that shows the learned keys must read them, and local scripts must not).
	Owner *[2]int

	mu           sync.Mutex
	entries      []hostEntry
	saveFail     bool
	needsNewline bool // the existing file ends without a line break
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
	// trusted marks keys entered by hand. Where they name a host, only they count.
	trusted bool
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
	h.needsNewline = len(data) > 0 && data[len(data)-1] != '\n'
	return h, nil
}

// Update changes the built-in agent's policy and hand-entered keys. Checks already in progress
// and new checks must share the same learned keys, including any that could not be saved.
func (h *HostKeys) Update(trusted []byte, policy Policy, forgotten map[string][]string) (int, error) {
	t, err := ParseHostKeys(trusted)
	if err != nil {
		return 0, err
	}
	for i := range t.entries {
		t.entries[i].trusted = true
	}
	h.mu.Lock()
	defer h.mu.Unlock()
	removed := 0
	if len(forgotten) > 0 {
		removed, err = Forget(h.Path, forgotten, h.Owner)
		if err != nil {
			return 0, err
		}
	}
	h.entries = slices.DeleteFunc(h.entries, func(e hostEntry) bool {
		return e.trusted || (!e.revoked && matchesForget(e.patterns, e.key, forgotten))
	})
	h.Policy = policy
	h.entries = append(t.entries, h.entries...)
	return removed, nil
}

// ParseHostKeys parses known_hosts content.
func ParseHostKeys(data []byte) (*HostKeys, error) {
	h := &HostKeys{Policy: Strict}
	for line := range bytes.Lines(data) {
		line = bytes.TrimSpace(line)
		if len(line) == 0 || line[0] == '#' {
			continue
		}
		marker, hosts, key, _, _, err := ssh.ParseKnownHosts(line)
		if err != nil {
			return nil, fmt.Errorf("known_hosts: %w", err)
		}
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
		// One check at a time, so two first connections to the same host learn one key, not two.
		h.mu.Lock()
		defer h.mu.Unlock()
		if h.Policy == Off {
			return nil
		}
		name := KnownName(hostname)
		candidates := h.candidates(name, via)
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

// fileLocks serializes appends with Forget's read and rename of the same file.
var fileLocks sync.Map

func fileLock(path string) *sync.Mutex {
	lock, _ := fileLocks.LoadOrStore(path, &sync.Mutex{})
	return lock.(*sync.Mutex)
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
	lock := fileLock(h.Path)
	lock.Lock()
	defer lock.Unlock()
	f, err := os.OpenFile(h.Path, os.O_APPEND|os.O_CREATE|os.O_WRONLY, 0o600)
	if err == nil {
		if h.Owner != nil {
			err = f.Chown(h.Owner[0], h.Owner[1])
		}
		if err == nil {
			// A final comment without a line break would hide the first learned key.
			if h.needsNewline {
				line = "\n" + line
			}
			_, err = f.WriteString(line)
			h.needsNewline = err != nil
		}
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
	h.mu.Lock()
	defer h.mu.Unlock()
	if h.Policy == Off {
		return nil
	}
	candidates := h.candidates(KnownName(address), via)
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

// candidates are the entries that count for a host: those scoped to its jump host if any, else its plain
// name's; and of those, only the hand-entered ones if any are.
func (h *HostKeys) candidates(name, via string) []hostEntry {
	var found []hostEntry
	if via != "" {
		found = h.matching(KnownName(via) + "/" + name)
	}
	if len(found) == 0 {
		found = h.matching(name)
	}
	var trusted []hostEntry
	for _, e := range found {
		if e.trusted {
			trusted = append(trusted, e)
		}
	}
	if len(trusted) > 0 {
		return trusted
	}
	return found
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

// Forget removes learned keys from a known_hosts file (spec 0042): every line whose names include one of the
// forgotten names and whose key has that name's fingerprint ("SHA256:…"). The file is rewritten through a temporary
// file and kept with its owner; it returns how many lines went. A missing file forgets nothing.
func Forget(path string, forgotten map[string][]string, owner *[2]int) (int, error) {
	lock := fileLock(path)
	lock.Lock()
	defer lock.Unlock()
	data, err := os.ReadFile(path)
	if os.IsNotExist(err) {
		return 0, nil
	}
	if err != nil {
		return 0, err
	}
	var kept bytes.Buffer
	removed := 0
	for _, line := range strings.SplitAfter(string(data), "\n") {
		if forgets(line, forgotten) {
			removed++
			continue
		}
		kept.WriteString(line)
	}
	if removed == 0 {
		return 0, nil
	}
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, kept.Bytes(), 0o600); err != nil {
		return 0, err
	}
	if owner != nil {
		if err := os.Chown(tmp, owner[0], owner[1]); err != nil {
			os.Remove(tmp)
			return 0, err
		}
	}
	if err := os.Rename(tmp, path); err != nil {
		os.Remove(tmp)
		return 0, err
	}
	return removed, nil
}

func forgets(line string, forgotten map[string][]string) bool {
	if strings.TrimSpace(line) == "" || strings.HasPrefix(strings.TrimSpace(line), "#") {
		return false
	}
	marker, hosts, key, _, _, err := ssh.ParseKnownHosts([]byte(line))
	if err != nil || marker != "" {
		return false
	}
	return matchesForget(hosts, key, forgotten)
}

func matchesForget(hosts []string, key ssh.PublicKey, forgotten map[string][]string) bool {
	if len(forgotten) == 0 {
		return false
	}
	fingerprint := ssh.FingerprintSHA256(key)
	for _, host := range hosts {
		if slices.Contains(forgotten[host], fingerprint) {
			return true
		}
	}
	return false
}

type forgottenKey struct {
	host, fingerprint string
}

const legacyForgetHeader = "# forgotten up to "

// Each host and fingerprint pair has its own request time. Earlier files had one time for the list.
func forgetTimes(data []byte) map[forgottenKey]time.Time {
	out := map[forgottenKey]time.Time{}
	var at time.Time
	for _, line := range strings.Split(string(data), "\n") {
		if strings.HasPrefix(line, legacyForgetHeader) || strings.HasPrefix(line, "# forgotten at ") {
			at, _ = time.Parse(time.RFC3339Nano, line[strings.LastIndexByte(line, ' ')+1:])
			continue
		}
		fields := strings.Fields(line)
		if len(fields) != 2 || strings.HasPrefix(fields[0], "#") {
			continue
		}
		out[forgottenKey{fields[0], fields[1]}] = at
	}
	return out
}

// PendingForget excludes requests that the agent already acknowledged, including after a restart.
func PendingForget(request, applied []byte) map[string][]string {
	previous := forgetTimes(applied)
	current := forgetTimes(request)
	oldAck := bytes.HasPrefix(applied, []byte(legacyForgetHeader))
	oldList := bytes.HasPrefix(request, []byte(legacyForgetHeader))
	pending := map[string][]string{}
	for key, at := range current {
		if done, ok := previous[key]; ok {
			if at.Equal(done) || (oldAck && !at.After(done)) {
				continue
			}
			// A legacy list with several entries cannot identify the one request that
			// changed. Keep keys learned again until a per-key request identifies them.
			if oldList && len(current) > 1 {
				continue
			}
		}
		pending[key.host] = append(pending[key.host], key.fingerprint)
	}
	return pending
}
