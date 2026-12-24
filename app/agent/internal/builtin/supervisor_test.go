package builtin

import (
	"context"
	"crypto/ed25519"
	"crypto/rand"
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/WS-EE/arbitaja/app/agent/internal/api"
	"github.com/WS-EE/arbitaja/app/agent/internal/config"
	"github.com/WS-EE/arbitaja/app/agent/internal/runner"
	"golang.org/x/crypto/ssh"
)

// fakeArbitaja answers each key with its own competition's assignment, like the agent API, and keeps the
// outcomes per key.
type fakeArbitaja struct {
	mu       sync.Mutex
	keys     map[string]int // key -> competition id
	polls    map[string]int
	outcomes map[string][]api.Outcome
}

func (f *fakeArbitaja) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	f.mu.Lock()
	defer f.mu.Unlock()
	key := r.Header.Get("X-API-KEY")
	id, ok := f.keys[key]
	if !ok {
		w.WriteHeader(http.StatusUnauthorized)
		return
	}
	switch r.URL.Path {
	case "/api/v2/scoring/agent/assignment":
		f.polls[key]++
		start := time.Now().Add(-time.Hour)
		json.NewEncoder(w).Encode(api.Assignment{
			Revision:    "r1",
			ServerTime:  time.Now(),
			Competition: api.Competition{ID: id, StartTime: &start, ScoringOpen: true},
			Agent:       api.Agent{ID: id, Name: "Server Built-in Agent", Concurrency: 1},
			Scripts:     []api.Script{{ID: 1, Interpreter: "sh", Body: "true"}},
			Checks: []api.Check{{ID: 10, ScriptID: 1, TargetHost: "web", Transport: "ssh", MatchRule: "exit_code",
				TimeoutSeconds: 5, Targets: []api.Target{{CompetitorID: 7, Address: "127.0.0.1:1"}}}},
		})
	case "/api/v2/scoring/agent/outcomes":
		body, _ := io.ReadAll(r.Body)
		var req struct{ Outcomes []api.Outcome }
		json.Unmarshal(body, &req)
		f.outcomes[key] = append(f.outcomes[key], req.Outcomes...)
		results := make([]api.OutcomeResult, len(req.Outcomes))
		for i, o := range req.Outcomes {
			results[i] = api.OutcomeResult{RunID: o.RunID, Status: "unchanged"}
		}
		json.NewEncoder(w).Encode(map[string]any{"results": results})
	default:
		w.WriteHeader(http.StatusNotFound)
	}
}

func (f *fakeArbitaja) pollsOf(key string) int {
	f.mu.Lock()
	defer f.mu.Unlock()
	return f.polls[key]
}

// lastError is the stderr of the key's latest outcome.
func (f *fakeArbitaja) lastError(key string) string {
	f.mu.Lock()
	defer f.mu.Unlock()
	o := f.outcomes[key]
	if len(o) == 0 {
		return ""
	}
	return o[len(o)-1].Stderr
}

func waitFor(t *testing.T, what string, cond func() bool) {
	t.Helper()
	deadline := time.Now().Add(10 * time.Second)
	for !cond() {
		if time.Now().After(deadline) {
			t.Fatalf("timed out waiting for %s", what)
		}
		time.Sleep(20 * time.Millisecond)
	}
}

func writeFile(t *testing.T, path, content string) {
	t.Helper()
	// As the backend does: a temporary file renamed into place, so the agent never reads half a file.
	if err := os.WriteFile(path+".tmp", []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := os.Rename(path+".tmp", path); err != nil {
		t.Fatal(err)
	}
}

func TestKeysFolderAndConfigurationAreWatched(t *testing.T) {
	fake := &fakeArbitaja{keys: map[string]int{"arb_one": 1, "arb_two": 2, "arb_one_new": 1},
		polls: map[string]int{}, outcomes: map[string][]api.Outcome{}}
	server := httptest.NewServer(fake)
	defer server.Close()
	dir := t.TempDir()
	keys := filepath.Join(dir, "keys")
	os.Mkdir(keys, 0o700)
	configPath := filepath.Join(dir, "config.json")
	password := filepath.Join(dir, "secret")
	os.WriteFile(password, []byte("pw"), 0o600)
	base := `"server_url": "` + server.URL + `/api/", "allow_plain_http": true, "known_hosts_dir": "` + dir + `"`
	writeFile(t, configPath, "{"+base+"}")
	writeFile(t, filepath.Join(keys, "1.key"), "arb_one\n")
	writeFile(t, filepath.Join(keys, "notes.txt"), "not a key")

	s := &Supervisor{ConfigPath: configPath, KeysDir: keys, Version: "test",
		Log:          slog.New(slog.NewTextHandler(io.Discard, nil)),
		KeysInterval: 50 * time.Millisecond, ConfigInterval: 20 * time.Millisecond,
		PollInterval: 50 * time.Millisecond, MinRoundInterval: 100 * time.Millisecond}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error)
	go func() { done <- s.Run(ctx) }()
	defer func() { cancel(); <-done }()

	waitFor(t, "competition 1's first outcome", func() bool {
		return strings.Contains(fake.lastError("arb_one"), "no user and identity_files or password_file for target host web: set it in competitions.1.ssh.default")
	})

	// A new key file starts a runner for its competition.
	writeFile(t, filepath.Join(keys, "2.key"), "arb_two")
	waitFor(t, "competition 2's polls", func() bool { return fake.pollsOf("arb_two") > 0 })

	// A login for competition 1 applies from its next run, without a restart, and only there.
	writeFile(t, configPath, "{"+base+`, "competitions": {"1": {"ssh": {"default": {"user": "root", "password_file": "`+password+`"}}}}}`)
	waitFor(t, "competition 1 to use its new login", func() bool {
		e := fake.lastError("arb_one")
		return e != "" && !strings.Contains(e, "no user")
	})
	waitFor(t, "competition 2's outcome", func() bool { return fake.lastError("arb_two") != "" })
	if e := fake.lastError("arb_two"); !strings.Contains(e, "competitions.2.ssh.default") {
		t.Errorf("competition 2 must not get competition 1's login: %q", e)
	}

	// A configuration that doesn't load keeps the previous one.
	writeFile(t, configPath, `{"server_url": "nonsense"}`)
	time.Sleep(100 * time.Millisecond)
	if s.cfg.Competitions["1"].SSH.Default.User != "root" {
		t.Error("a broken configuration replaced the working one")
	}

	// A changed key file restarts the runner with the new key.
	writeFile(t, filepath.Join(keys, "1.key"), "arb_one_new")
	waitFor(t, "the new key's polls", func() bool { return fake.pollsOf("arb_one_new") > 0 })
	before := fake.pollsOf("arb_one")
	time.Sleep(200 * time.Millisecond)
	if fake.pollsOf("arb_one") != before {
		t.Error("the old key is still polling")
	}

	// A removed key file stops its runner.
	os.Remove(filepath.Join(keys, "2.key"))
	time.Sleep(150 * time.Millisecond)
	stopped := fake.pollsOf("arb_two")
	time.Sleep(200 * time.Millisecond)
	if fake.pollsOf("arb_two") != stopped {
		t.Error("competition 2 is still polling after its key was removed")
	}
}

func TestWaitsForTheConfiguration(t *testing.T) {
	fake := &fakeArbitaja{keys: map[string]int{"arb_one": 1}, polls: map[string]int{}, outcomes: map[string][]api.Outcome{}}
	server := httptest.NewServer(fake)
	defer server.Close()
	dir := t.TempDir()
	keys := filepath.Join(dir, "keys")
	os.Mkdir(keys, 0o700)
	writeFile(t, filepath.Join(keys, "1.key"), "arb_one")
	configPath := filepath.Join(dir, "config.json")

	s := &Supervisor{ConfigPath: configPath, KeysDir: keys, Version: "test",
		Log:          slog.New(slog.NewTextHandler(io.Discard, nil)),
		KeysInterval: 50 * time.Millisecond, ConfigInterval: 20 * time.Millisecond,
		PollInterval: 50 * time.Millisecond, MinRoundInterval: 100 * time.Millisecond}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() { done <- s.Run(ctx) }()
	defer func() { cancel(); <-done }()

	// No configuration yet: the agent waits instead of exiting.
	select {
	case err := <-done:
		t.Fatalf("Run returned before the configuration existed: %v", err)
	case <-time.After(150 * time.Millisecond):
	}
	writeFile(t, configPath, `{"server_url": "`+server.URL+`/api/", "allow_plain_http": true}`)
	waitFor(t, "competition 1's polls", func() bool { return fake.pollsOf("arb_one") > 0 })
}

func TestStopsWhileWaitingForTheConfiguration(t *testing.T) {
	s := &Supervisor{ConfigPath: filepath.Join(t.TempDir(), "config.json"), KeysDir: t.TempDir(), Version: "test",
		Log: slog.New(slog.NewTextHandler(io.Discard, nil)), ConfigInterval: 20 * time.Millisecond}
	ctx, cancel := context.WithTimeout(context.Background(), 100*time.Millisecond)
	defer cancel()
	if err := s.Run(ctx); err != nil {
		t.Fatalf("Run = %v, want nil after a stop while waiting", err)
	}
}

func TestABrokenConfigurationAtStartIsAnError(t *testing.T) {
	configPath := filepath.Join(t.TempDir(), "config.json")
	writeFile(t, configPath, `{"server_url": "nonsense"}`)
	s := &Supervisor{ConfigPath: configPath, KeysDir: t.TempDir(), Version: "test",
		Log: slog.New(slog.NewTextHandler(io.Discard, nil))}
	if err := s.Run(context.Background()); err == nil {
		t.Fatal("Run accepted a configuration that doesn't load")
	}
}

func TestCompetitionsListsOnlyKeyFiles(t *testing.T) {
	dir := t.TempDir()
	for _, name := range []string{"10.key", "2.key", "x.key", "3.key.tmp", ".key", "4.txt"} {
		os.WriteFile(filepath.Join(dir, name), []byte("arb_k"), 0o600)
	}
	os.Mkdir(filepath.Join(dir, "5.key"), 0o700)
	ids, err := Competitions(dir)
	if err != nil {
		t.Fatal(err)
	}
	if strings.Join(ids, ",") != "2,10" {
		t.Errorf("ids = %v", ids)
	}
}

func newHostKey(t *testing.T) ssh.PublicKey {
	t.Helper()
	pub, _, err := ed25519.GenerateKey(rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	key, err := ssh.NewPublicKey(pub)
	if err != nil {
		t.Fatal(err)
	}
	return key
}

func TestReloadSharesLearnedKeysWithAnInFlightCheck(t *testing.T) {
	for _, first := range []string{"running", "new"} {
		t.Run(first, func(t *testing.T) {
			s := &Supervisor{cfg: &config.Config{KnownHostsDir: t.TempDir(), TrustedHostsDir: t.TempDir()}}
			r := &competitionRunner{id: "3", exec: &runner.Executor{}, log: slog.Default()}
			s.refreshFiles(r, true)
			before := r.exec.SSH.HostKeys.Callback("jump:22")
			s.refreshFiles(r, true)
			after := r.exec.SSH.HostKeys.Callback("jump:22")
			if first == "new" {
				before, after = after, before
			}
			const address = "10.0.0.1:22"
			key, other := newHostKey(t), newHostKey(t)
			if err := before(address, nil, key); err != nil {
				t.Fatal(err)
			}
			if err := after(address, nil, other); err == nil {
				t.Fatal("the second check accepted a different key")
			}
			if err := after(address, nil, key); err != nil {
				t.Fatal(err)
			}
			trusted, learned, _ := s.paths(r.id)
			data, err := os.ReadFile(learned)
			if err != nil || string(data) != "jump/10.0.0.1 "+string(ssh.MarshalAuthorizedKey(key)) {
				t.Fatalf("want only the first key, got %q, %v", data, err)
			}
			writeFile(t, trusted, "jump/10.0.0.1 "+string(ssh.MarshalAuthorizedKey(other)))
			s.refreshFiles(r, false)
			check := r.exec.SSH.HostKeys.Callback("jump:22")
			if check(address, nil, other) != nil || check(address, nil, key) == nil {
				t.Fatal("the hand-entered key must take precedence after a reload")
			}
		})
	}
}

func TestReloadRetriesUnreadableHostKeysWithoutLosingLearnedKeys(t *testing.T) {
	s := &Supervisor{cfg: &config.Config{TrustedHostsDir: t.TempDir(), HostKeyChecking: "strict"}}
	r := &competitionRunner{id: "3", exec: &runner.Executor{}, log: slog.Default()}
	const address = "10.0.0.1:22"
	s.refreshFiles(r, true)
	key := newHostKey(t)
	if r.exec.SSH == nil || r.exec.SSH.HostKeys.Callback("")(address, nil, key) == nil {
		t.Fatal("strict with no host key files must reject unknown hosts")
	}
	s.cfg.HostKeyChecking = "accept-new"
	s.refreshFiles(r, true)
	if err := r.exec.SSH.HostKeys.Callback("")(address, nil, key); err != nil {
		t.Fatal(err)
	}

	// No learned file is configured. The key must survive in memory, even across a failed reload.
	trusted, _, _ := s.paths(r.id)
	if err := os.Mkdir(trusted, 0o700); err != nil {
		t.Fatal(err)
	}
	s.refreshFiles(r, false)
	if r.exec.SSH != nil {
		t.Fatal("SSH checks stayed enabled with an unreadable trusted file")
	}
	if err := os.Remove(trusted); err != nil {
		t.Fatal(err)
	}
	s.refreshFiles(r, false)
	if r.exec.SSH == nil || r.exec.SSH.HostKeys.Callback("")(address, nil, key) != nil {
		t.Fatal("checks did not recover after the file was removed")
	}
	if r.exec.SSH.HostKeys.Callback("")(address, nil, newHostKey(t)) == nil {
		t.Fatal("the key learned in memory was lost")
	}
}

func TestOverlappingForgetRequests(t *testing.T) {
	s := &Supervisor{cfg: &config.Config{KnownHostsDir: t.TempDir(), ForgetDir: t.TempDir()}}
	r := &competitionRunner{id: "3", exec: &runner.Executor{}, log: slog.Default()}
	_, learned, forget := s.paths(r.id)
	a, b := newHostKey(t), newHostKey(t)
	lineA := "host-a " + ssh.FingerprintSHA256(a) + "\n"
	lineB := "host-b " + ssh.FingerprintSHA256(b) + "\n"
	first := "# forgotten at 2026-12-24T11:00:00Z\n" + lineA
	second := "# forgotten at 2026-12-24T11:01:00Z\n" + lineB
	writeFile(t, learned, "host-a "+string(ssh.MarshalAuthorizedKey(a))+"host-b "+string(ssh.MarshalAuthorizedKey(b)))
	writeFile(t, forget, first)
	s.refreshFiles(r, true)
	if err := r.exec.SSH.HostKeys.Callback("")("host-a:22", nil, a); err != nil {
		t.Fatal(err)
	}

	// The backend adds B before pruning A. Even a restarted runner must recognise the acknowledgement for A.
	writeFile(t, forget, first+second)
	r = &competitionRunner{id: "3", exec: &runner.Executor{}, log: slog.Default()}
	s.refreshFiles(r, true)
	if data, err := os.ReadFile(learned); err != nil || string(data) != "host-a "+string(ssh.MarshalAuthorizedKey(a)) {
		t.Fatalf("want only A after the request for B, got %q, %v", data, err)
	}
	check := r.exec.SSH.HostKeys.Callback("")
	if check("host-a:22", nil, newHostKey(t)) == nil {
		t.Fatal("the request for B removed A again")
	}
	if err := check("host-b:22", nil, b); err != nil {
		t.Fatal(err)
	}
	// Pruning just A must not apply B again. A new request for B must still work.
	writeFile(t, forget, second)
	s.refreshFiles(r, false)
	if check("host-b:22", nil, newHostKey(t)) == nil {
		t.Fatal("pruning A removed B again")
	}
	writeFile(t, forget, "# forgotten at 2026-12-24T11:01:00.000001Z\n"+lineB)
	s.refreshFiles(r, false)
	if err := check("host-b:22", nil, newHostKey(t)); err != nil {
		t.Fatalf("a new request for B did not remove its key: %v", err)
	}
}

func TestForgetIsAppliedOnceAndReported(t *testing.T) {
	dir := t.TempDir()
	state, forget := filepath.Join(dir, "state"), filepath.Join(dir, "forget")
	os.MkdirAll(state, 0o700)
	os.MkdirAll(forget, 0o700)
	key := newHostKey(t)
	fp := ssh.FingerprintSHA256(key)
	writeFile(t, filepath.Join(state, "known_hosts-3"), "10.0.0.1 "+string(ssh.MarshalAuthorizedKey(key)))
	writeFile(t, filepath.Join(forget, "3"), "10.0.0.1 "+fp+"\n")
	s := &Supervisor{Log: slog.New(slog.NewTextHandler(io.Discard, nil)),
		cfg: &config.Config{KnownHostsDir: state, ForgetDir: forget}}
	r := &competitionRunner{id: "3", exec: &runner.Executor{}, log: s.Log}

	s.refreshFiles(r, true)

	applied, err := os.ReadFile(filepath.Join(state, "forget-applied-3"))
	if err != nil || string(applied) != "10.0.0.1 "+fp+"\n" {
		t.Fatalf("applied forget list = %q, %v", applied, err)
	}
	learned, _ := os.ReadFile(filepath.Join(state, "known_hosts-3"))
	if strings.Contains(string(learned), "10.0.0.1") {
		t.Fatalf("the forgotten key is still learned: %q", learned)
	}

	// The same host can return with the same key before the backend clears the request.
	if err := r.exec.SSH.HostKeys.Callback("")("10.0.0.1:22", nil, key); err != nil {
		t.Fatal(err)
	}
	s.refreshFiles(r, true)
	r = &competitionRunner{id: "3", exec: &runner.Executor{}, log: s.Log}
	s.refreshFiles(r, true)
	learned, err = os.ReadFile(filepath.Join(state, "known_hosts-3"))
	if err != nil || !strings.Contains(string(learned), "10.0.0.1") {
		t.Fatalf("a reload or restart removed the key again: %q, %v", learned, err)
	}

	// A new request for the same key has a different timestamp.
	writeFile(t, filepath.Join(forget, "3"), "# forgotten up to 2026-12-24T12:00:00Z\n10.0.0.1 "+fp+"\n")
	s.refreshFiles(r, false)
	if err := r.exec.SSH.HostKeys.Callback("")("10.0.0.1:22", nil, newHostKey(t)); err != nil {
		t.Fatalf("the new request did not remove the key: %v", err)
	}

	// The backend empties the forget list once it saw it applied: the report goes too.
	writeFile(t, filepath.Join(forget, "3"), "")
	s.refreshFiles(r, false)
	if _, err := os.Stat(filepath.Join(state, "forget-applied-3")); !os.IsNotExist(err) {
		t.Fatalf("the applied forget list should be gone: %v", err)
	}
}

// Two competitions may use the same address for different machines: each learns into its own file, so under
// accept-new both first keys are trusted and neither is refused as a changed key (spec 0042).
func TestCompetitionsLearnHostKeysSeparately(t *testing.T) {
	dir := t.TempDir()
	s := &Supervisor{cfg: &config.Config{KnownHostsDir: dir, TrustedHostsDir: t.TempDir()}}
	keyOf := map[string]ssh.PublicKey{"1": newHostKey(t), "2": newHostKey(t)}
	load := func(id string) ssh.HostKeyCallback {
		t.Helper()
		r := &competitionRunner{id: id, exec: &runner.Executor{}, log: slog.Default()}
		s.refreshFiles(r, true)
		if r.exec.SSH == nil {
			t.Fatalf("competition %s failed to load SSH settings", id)
		}
		return r.exec.SSH.HostKeys.Callback("")
	}
	for _, id := range []string{"1", "2"} {
		trusted, _, _ := s.paths(id)
		const comment = "# no hand-entered keys yet\n"
		writeFile(t, trusted, comment)
		if err := load(id)("10.0.0.10:22", nil, keyOf[id]); err != nil {
			t.Fatalf("competition %s: first key refused: %v", id, err)
		}
		if data, err := os.ReadFile(trusted); err != nil || string(data) != comment {
			t.Fatalf("competition %s: learned keys must never go to the trusted file", id)
		}
	}
	s.cfg.HostKeyChecking = "strict"
	for _, id := range []string{"1", "2"} {
		check := load(id)
		if err := check("10.0.0.10:22", nil, keyOf[id]); err != nil {
			t.Errorf("competition %s: its learned key isn't kept: %v", id, err)
		}
		other := keyOf[map[string]string{"1": "2", "2": "1"}[id]]
		if err := check("10.0.0.10:22", nil, other); err == nil {
			t.Errorf("competition %s accepts the other competition's key", id)
		}
	}
}
