//go:build unix

package runner

import (
	"context"
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/WS-EE/arbitaja/app/agent/internal/api"
	"github.com/WS-EE/arbitaja/app/agent/internal/config"
	"github.com/WS-EE/arbitaja/app/agent/internal/transport"
)

const key = "arb_agentkey"

// fakeArbitaja serves an assignment and collects outcomes, like the agent API.
type fakeArbitaja struct {
	mu         sync.Mutex
	assignment api.Assignment
	refuse     bool
	outcomes   []api.Outcome
	late       int
	notMod     int
	seen       []string // every request's headers and body, to check for leaked secrets
}

func (f *fakeArbitaja) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	f.mu.Lock()
	defer f.mu.Unlock()
	body, _ := io.ReadAll(r.Body)
	headers, _ := json.Marshal(r.Header)
	f.seen = append(f.seen, string(headers)+string(body))
	if r.Header.Get("X-API-KEY") != key || f.refuse {
		w.WriteHeader(http.StatusUnauthorized)
		w.Write([]byte(`{"error":"Unauthorized","message":"Authentication required"}`))
		return
	}
	switch {
	case r.Method == http.MethodGet && r.URL.Path == "/api/v2/scoring/agent/assignment":
		f.assignment.ServerTime = time.Now()
		etag := `"` + f.assignment.Revision + `"`
		if r.Header.Get("If-None-Match") == etag {
			f.notMod++
			w.WriteHeader(http.StatusNotModified)
			return
		}
		w.Header().Set("ETag", etag)
		json.NewEncoder(w).Encode(f.assignment)
	case r.Method == http.MethodPost && r.URL.Path == "/api/v2/scoring/agent/outcomes":
		var req struct{ Outcomes []api.Outcome }
		json.Unmarshal(body, &req)
		f.outcomes = append(f.outcomes, req.Outcomes...)
		results := make([]api.OutcomeResult, len(req.Outcomes))
		for i, o := range req.Outcomes {
			results[i] = api.OutcomeResult{RunID: o.RunID, Status: "recorded"}
			if f.assignment.Competition.AgentScoringClosedAt != nil {
				results[i].Status = "refused"
				f.late++
			}
		}
		json.NewEncoder(w).Encode(map[string]any{"results": results})
	default:
		w.WriteHeader(http.StatusNotFound)
	}
}

func (f *fakeArbitaja) update(change func(a *api.Assignment)) {
	f.mu.Lock()
	defer f.mu.Unlock()
	change(&f.assignment)
}

func (f *fakeArbitaja) results() map[[2]int]string {
	f.mu.Lock()
	defer f.mu.Unlock()
	out := map[[2]int]string{}
	for _, o := range f.outcomes {
		out[[2]int{o.CheckID, o.CompetitorID}] = o.Outcome
	}
	return out
}

func ptr(t time.Time) *time.Time { return &t }

func assignment() api.Assignment {
	start, end := time.Now().Add(-2*time.Hour), time.Now().Add(-time.Hour) // after the end time
	team := func(id int, n string) api.Target {
		return api.Target{CompetitorID: id, Variables: map[string]string{"team": n}, Address: "10.0." + n + ".10"}
	}
	withExpected := func(t api.Target, expected, pattern string) api.Target {
		t.ExpectedOutput, t.Pattern = expected, pattern
		return t
	}
	return api.Assignment{
		Revision:    "r1",
		Competition: api.Competition{ID: 1, StartTime: &start, EndTime: &end, ScoringOpen: true},
		Agent:       api.Agent{ID: 1, Name: "a", RoundIntervalSeconds: 0, Concurrency: 2},
		Scripts: []api.Script{
			{ID: 1, Interpreter: "sh", Body: `[ "$ARB_VAR_TEAM" = 7 ] && [ "$ARB_TARGET" = 10.0.7.10 ]`},
			{ID: 2, Interpreter: "sh", Body: `echo "team$ARB_VAR_TEAM.ws.ee"`},
			{ID: 3, Interpreter: "sh", Body: `echo started; sleep 5`},
			{ID: 4, Interpreter: "bash", Body: `echo hi`},
		},
		Checks: []api.Check{
			{ID: 10, ScriptID: 1, TargetHost: "web", Transport: "local", MatchRule: "exit_code", Targets: []api.Target{team(7, "7"), team(8, "8")}},
			{ID: 11, ScriptID: 2, TargetHost: "web", Transport: "local", MatchRule: "exact",
				Targets: []api.Target{withExpected(team(7, "7"), "team7.ws.ee", ""), withExpected(team(8, "8"), "team9.ws.ee", "")}},
			{ID: 12, ScriptID: 2, TargetHost: "web", Transport: "local", MatchRule: "regex",
				Targets: []api.Target{withExpected(team(7, "7"), "", `^team7\.ws\.ee$`)}},
			{ID: 13, ScriptID: 3, TargetHost: "web", Transport: "local", MatchRule: "exit_code", TimeoutSeconds: 1, Targets: []api.Target{team(7, "7")}},
			{ID: 14, ScriptID: 4, TargetHost: "dc1", Transport: "ssh", MatchRule: "exit_code", Targets: []api.Target{team(7, "7")}},
		},
	}
}

type harness struct {
	fake   *fakeArbitaja
	runner *Runner
	rounds atomic.Int32
	cancel context.CancelFunc
	done   chan struct{}
}

func start(t *testing.T, fake *fakeArbitaja, proxy string, setup ...func(*Runner)) *harness {
	t.Helper()
	if os.Geteuid() == 0 {
		t.Skip("local checks are refused as root")
	}
	server := httptest.NewServer(fake)
	t.Cleanup(server.Close)
	secret := filepath.Join(t.TempDir(), "dc1-password")
	os.WriteFile(secret, []byte("s3cret-ssh-password"), 0o600)
	cfg := &config.Config{ServerURL: server.URL + "/api/", AllowPlainHTTP: true,
		SSH: config.SSH{Default: config.Login{User: "Administrator", PasswordFile: secret}}}
	client, err := api.New(api.Options{ServerURL: cfg.ServerURL, Key: key, ProxyURL: proxy, Version: "test"})
	if err != nil {
		t.Fatal(err)
	}
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	reporter := NewReporter(client, log)
	reporter.FlushEvery = 50 * time.Millisecond
	h := &harness{fake: fake, done: make(chan struct{})}
	h.runner = &Runner{
		Client: client, Reporter: reporter, Log: log, PollInterval: 100 * time.Millisecond, MinRoundInterval: 300 * time.Millisecond,
		AfterRound: func(int) { h.rounds.Add(1) },
	}
	h.runner.Exec = &Executor{Config: cfg, Local: &transport.Local{}, Now: h.runner.Now}
	for _, f := range setup {
		f(h.runner)
	}
	ctx, cancel := context.WithCancel(context.Background())
	h.cancel = cancel
	go func() { h.runner.Run(ctx); close(h.done) }()
	t.Cleanup(func() { cancel(); <-h.done })
	return h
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

func TestRoundsReportEachOutcome(t *testing.T) {
	fake := &fakeArbitaja{assignment: assignment()}
	h := start(t, fake, "")
	waitFor(t, "the first round's outcomes", func() bool { return len(fake.results()) == 7 })
	want := map[[2]int]string{
		{10, 7}: "pass", {10, 8}: "fail", // exit code, with the variables and the target set
		{11, 7}: "pass", {11, 8}: "fail", // exact, filled-in expected output
		{12, 7}: "pass",  // regex
		{13, 7}: "fail",  // past its timeout
		{14, 7}: "error", // ssh without known_hosts can't run
	}
	got := fake.results()
	for k, v := range want {
		if got[k] != v {
			t.Errorf("check %d competitor %d: %q, want %q", k[0], k[1], got[k], v)
		}
	}
	fake.mu.Lock()
	for _, o := range fake.outcomes {
		if o.CheckID == 13 && !strings.Contains(o.Stderr, "timeout") {
			t.Errorf("the timed-out run should say so on stderr: %q", o.Stderr)
		}
		if len(o.RunID) != 36 || o.StartedAt.IsZero() {
			t.Errorf("bad run id or start: %+v", o)
		}
	}
	for _, seen := range fake.seen {
		if strings.Contains(seen, "s3cret-ssh-password") {
			t.Error("the agent sent its SSH password to Arbitaja")
		}
	}
	fake.mu.Unlock()
	waitFor(t, "an unchanged assignment answering 304", func() bool { fake.mu.Lock(); defer fake.mu.Unlock(); return fake.notMod > 0 })
	waitFor(t, "a second round after the end time", func() bool { return h.rounds.Load() >= 2 })
}

func TestClosingStopsRounds(t *testing.T) {
	fake := &fakeArbitaja{assignment: assignment()}
	h := start(t, fake, "")
	waitFor(t, "a round", func() bool { return h.rounds.Load() >= 1 })
	fake.update(func(a *api.Assignment) {
		a.Revision = "r2"
		a.Competition.AgentScoringClosedAt = ptr(time.Now())
		a.Competition.ScoringOpen = false
	})
	time.Sleep(2 * time.Second) // polls see the close, and a round (with its timed-out check) ends
	after := h.rounds.Load()
	time.Sleep(1500 * time.Millisecond)
	if h.rounds.Load() != after {
		t.Fatal("rounds went on after agent scoring was closed")
	}
}

// Hold the only execution slot until the agent has received the new assignment.
func startQueuedRound(t *testing.T) (*harness, string) {
	t.Helper()
	dir := t.TempDir()
	target := api.Target{CompetitorID: 7, Address: dir}
	a := assignment()
	a.Agent.Concurrency = 1
	a.Scripts = []api.Script{
		{ID: 1, Interpreter: "sh", Body: `touch "$ARB_TARGET/started"
while [ ! -f "$ARB_TARGET/finish" ]; do sleep 0.02; done`},
		{ID: 2, Interpreter: "sh", Body: `touch "$ARB_TARGET/queued"`},
	}
	a.Checks = []api.Check{
		{ID: 1, ScriptID: 1, Transport: "local", MatchRule: "exit_code", Targets: []api.Target{target}},
		{ID: 2, ScriptID: 2, Transport: "local", MatchRule: "exit_code", Targets: []api.Target{target}},
	}
	fake := &fakeArbitaja{assignment: a}
	h := start(t, fake, "")
	waitFor(t, "the first script to start", func() bool {
		_, err := os.Stat(filepath.Join(dir, "started"))
		return err == nil
	})
	return h, dir
}

func finishQueuedRound(t *testing.T, h *harness, dir, revision string) {
	t.Helper()
	waitFor(t, "the updated assignment", func() bool {
		a, _ := h.runner.current()
		return a != nil && a.Revision == revision
	})
	if err := os.WriteFile(filepath.Join(dir, "finish"), nil, 0o600); err != nil {
		t.Fatal(err)
	}
	waitFor(t, "the current round to finish", func() bool { return h.rounds.Load() >= 1 })
	if _, err := os.Stat(filepath.Join(dir, "queued")); !os.IsNotExist(err) {
		t.Fatal("the queued script started after the assignment changed")
	}
}

func TestReassignmentStopsQueuedScripts(t *testing.T) {
	h, dir := startQueuedRound(t)
	h.fake.update(func(a *api.Assignment) {
		a.Revision = "reassigned"
		a.Checks = a.Checks[1:]
		a.Checks[0].ID = 3
		a.Scripts[1].Body = "true"
	})
	finishQueuedRound(t, h, dir, "reassigned")
	waitFor(t, "the new assignment to run", func() bool {
		return h.fake.results()[[2]int{3, 7}] == "pass"
	})
	if results := h.fake.results(); results[[2]int{1, 7}] != "pass" || len(results) != 2 {
		t.Fatalf("want only the running check and the new check, got %v", results)
	}
}

func TestClosingStopsQueuedScriptsUntilReopened(t *testing.T) {
	h, dir := startQueuedRound(t)
	fake := h.fake
	fake.update(func(a *api.Assignment) {
		a.Revision = "closed"
		a.Competition.AgentScoringClosedAt = ptr(time.Now())
		a.Competition.ScoringOpen = false
	})
	finishQueuedRound(t, h, dir, "closed")
	waitFor(t, "the refusal of the late outcome", func() bool {
		fake.mu.Lock()
		defer fake.mu.Unlock()
		return fake.late == 1
	})
	fake.update(func(a *api.Assignment) {
		a.Revision = "reopened"
		a.Competition.AgentScoringClosedAt = nil
		a.Competition.ScoringOpen = true
	})
	waitFor(t, "both scripts to run after reopening", func() bool {
		return h.rounds.Load() >= 2 && fake.results()[[2]int{2, 7}] == "pass"
	})
}

func TestLargeScriptOutput(t *testing.T) {
	if os.Geteuid() == 0 {
		t.Skip("local checks are refused as root")
	}
	exec := &Executor{Local: &transport.Local{}}
	for _, tc := range []struct {
		name, rule, args, want string
	}{
		{"before", "contains", "16", "pass"},
		{"across", "contains", "1048574", "pass"},
		{"after", "contains", "1048577", "pass"},
		{"absent", "contains", "1048577 absent", "fail"},
		{"exit code", "exit_code", "1048577", "pass"},
		{"exact", "exact", "1048577", "error"},
		{"regex", "regex", "1048577", "error"},
		{"wildcard", "wildcard", "1048577", "error"},
	} {
		t.Run(tc.name, func(t *testing.T) {
			out, ok := exec.Run(context.Background(), Job{
				Check: api.Check{Transport: "local", MatchRule: tc.rule, Args: tc.args},
				Script: api.Script{Interpreter: "sh", Body: `
printf '%*s' "$1" ''
printf '%s' "${2-marker}"
printf '%8192s' '' >&2
printf '%8192s' ''
`},
				Target: api.Target{ExpectedOutput: "marker", Pattern: "^ *$"},
			})
			if !ok || out.Outcome != tc.want {
				t.Fatalf("outcome = %q, want %q", out.Outcome, tc.want)
			}
			if len(out.Stdout) != ReportedOutput || len(out.Stderr) != ReportedOutput {
				t.Fatalf("output size: stdout %d, stderr %d", len(out.Stdout), len(out.Stderr))
			}
			if tc.want == "error" && !strings.Contains(out.Stderr, "stdout") {
				t.Error("the agent did not report which output exceeded the limit")
			}
		})
	}
}

func TestNoRoundsBeforeTheStart(t *testing.T) {
	a := assignment()
	a.Competition.StartTime = ptr(time.Now().Add(time.Hour))
	a.Competition.ScoringOpen = false
	fake := &fakeArbitaja{assignment: a}
	h := start(t, fake, "")
	time.Sleep(time.Second)
	if h.rounds.Load() != 0 {
		t.Fatal("a round ran before the start")
	}
}

func TestRoundsStartWhenTheStartPassesBetweenPolls(t *testing.T) {
	a := assignment()
	a.Competition.StartTime = ptr(time.Now().Add(500 * time.Millisecond))
	a.Competition.ScoringOpen = false // Arbitaja's answer before the start
	fake := &fakeArbitaja{assignment: a}
	h := start(t, fake, "", func(r *Runner) { r.PollInterval = time.Hour }) // only the first poll counts
	waitFor(t, "a round after the start", func() bool { return h.rounds.Load() >= 1 })
}

func TestARefusedKeyStopsRounds(t *testing.T) {
	fake := &fakeArbitaja{assignment: assignment()}
	h := start(t, fake, "")
	waitFor(t, "a round", func() bool { return h.rounds.Load() >= 1 })
	fake.mu.Lock()
	fake.refuse = true
	fake.mu.Unlock()
	time.Sleep(2 * time.Second)
	after := h.rounds.Load()
	time.Sleep(1500 * time.Millisecond)
	if h.rounds.Load() != after {
		t.Fatal("rounds went on while Arbitaja refused the key")
	}
}

func TestReachesArbitajaThroughAWebProxy(t *testing.T) {
	var proxied atomic.Int32
	proxy := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if !r.URL.IsAbs() {
			http.Error(w, "not a proxy request", http.StatusBadRequest)
			return
		}
		proxied.Add(1)
		out, _ := http.NewRequest(r.Method, r.URL.String(), r.Body)
		out.Header = r.Header.Clone()
		resp, err := http.DefaultTransport.RoundTrip(out)
		if err != nil {
			http.Error(w, err.Error(), http.StatusBadGateway)
			return
		}
		defer resp.Body.Close()
		for k, v := range resp.Header {
			w.Header()[k] = v
		}
		w.WriteHeader(resp.StatusCode)
		io.Copy(w, resp.Body)
	}))
	t.Cleanup(proxy.Close)
	fake := &fakeArbitaja{assignment: assignment()}
	start(t, fake, proxy.URL)
	waitFor(t, "outcomes through the proxy", func() bool { return len(fake.results()) == 7 })
	if proxied.Load() == 0 {
		t.Fatal("no request went through the proxy")
	}
}

func TestCutKeepsWholeCharacters(t *testing.T) {
	s := strings.Repeat("a", ReportedOutput-1) + "ü"
	if got := cut(s); got != strings.Repeat("a", ReportedOutput-1) {
		t.Fatalf("cut length %d", len(got))
	}
	if got := cut("bad \xff byte"); got != "bad � byte" {
		t.Fatalf("cut = %q", got)
	}
}
