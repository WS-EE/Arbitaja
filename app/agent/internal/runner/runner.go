package runner

import (
	"context"
	"log/slog"
	"sync"
	"time"

	"github.com/WS-EE/arbitaja/app/agent/internal/api"
)

const (
	defaultPollInterval = 30 * time.Second
	minRoundInterval    = 30 * time.Second
	maxConcurrency      = 64
)

// Runner polls the assignment and runs rounds from the competition's start until agent scoring is closed,
// by Arbitaja's clock. Rounds go on after the end time. Before the start, after closing, and while Arbitaja
// refuses the key, it only polls.
type Runner struct {
	Client       *api.Client
	Exec         *Executor
	Reporter     *Reporter
	Log          *slog.Logger
	PollInterval time.Duration
	// MinRoundInterval is the shortest wait between rounds; default 30 seconds, as Arbitaja enforces.
	MinRoundInterval time.Duration
	// AfterRound, if set, is called after each round (for tests).
	AfterRound func(jobs int)

	mu         sync.RWMutex
	assignment *api.Assignment
	etag       string
	offset     time.Duration // Arbitaja's clock minus the agent's
	polledAt   time.Time     // Arbitaja's clock at the last successful poll
	refused    string
}

// Now is Arbitaja's clock, corrected for the agent's skew.
func (r *Runner) Now() time.Time {
	r.mu.RLock()
	defer r.mu.RUnlock()
	return time.Now().Add(r.offset)
}

// Poll fetches the assignment once.
func (r *Runner) Poll(ctx context.Context) error {
	r.mu.RLock()
	etag := r.etag
	r.mu.RUnlock()
	f, err := r.Client.Assignment(ctx, etag)
	r.mu.Lock()
	defer r.mu.Unlock()
	if err != nil {
		if api.IsRefusal(err) {
			// A disabled agent, a revoked key or a removed role stops rounds at once.
			if r.refused != err.Error() {
				r.Log.Error("Arbitaja refuses this agent; no rounds until it accepts the key again", "error", err)
			}
			r.refused = err.Error()
			r.assignment, r.etag = nil, ""
			return err
		}
		r.Log.Warn("couldn't fetch the assignment", "error", err)
		return err
	}
	if r.refused != "" {
		r.Log.Info("Arbitaja accepts the agent again")
		r.refused = ""
	}
	if !f.ServerTime.IsZero() {
		r.offset = f.ServerTime.Sub(f.LocalTime)
		r.polledAt = f.ServerTime
	}
	if f.NotModified {
		return nil
	}
	a := f.Assignment
	if r.assignment == nil || r.assignment.Revision != a.Revision {
		targets := 0
		for _, c := range a.Checks {
			targets += len(c.Targets)
		}
		r.Log.Info("assignment", "revision", a.Revision, "checks", len(a.Checks), "runs_per_round", targets,
			"scoring_open", a.Competition.ScoringOpen, "clock_skew", r.offset.Round(time.Millisecond))
	}
	r.assignment, r.etag = a, f.ETag
	return nil
}

func (r *Runner) current() (*api.Assignment, time.Time) {
	r.mu.RLock()
	defer r.mu.RUnlock()
	return r.assignment, r.polledAt
}

// open says whether rounds run now: started by Arbitaja's clock, and agent scoring not closed. Arbitaja's
// scoring_open decides, except that the start may pass between two polls.
func (r *Runner) open(a *api.Assignment, polledAt time.Time) bool {
	c := a.Competition
	if c.AgentScoringClosedAt != nil || c.StartTime == nil || r.Now().Before(*c.StartTime) {
		return false
	}
	return c.ScoringOpen || polledAt.Before(*c.StartTime)
}

// Run works until ctx ends.
func (r *Runner) Run(ctx context.Context) {
	go r.Reporter.Run(ctx)
	defer func() { <-r.Reporter.Done() }()
	if r.PollInterval <= 0 {
		r.PollInterval = defaultPollInterval
	}
	_ = r.Poll(ctx)
	go func() {
		ticker := time.NewTicker(r.PollInterval)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				_ = r.Poll(ctx)
			}
		}
	}()

	var next time.Time
	wasOpen := false
	tick := time.NewTicker(200 * time.Millisecond)
	defer tick.Stop()
	for {
		a, polledAt := r.current()
		isOpen := a != nil && r.open(a, polledAt)
		if isOpen != wasOpen && a != nil {
			if isOpen {
				r.Log.Info("agent scoring is open: running rounds")
			} else {
				r.Log.Info("agent scoring isn't open: only polling")
			}
			wasOpen = isOpen
		}
		if isOpen && !r.Now().Before(next) {
			jobs := r.round(ctx, a)
			if ctx.Err() != nil {
				return
			}
			next = r.Now().Add(r.roundInterval(a))
			if r.AfterRound != nil {
				r.AfterRound(jobs)
			}
		}
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
		}
	}
}

// round runs every check for every competitor, at most `concurrency` at a time, and returns how many ran.
func (r *Runner) round(ctx context.Context, a *api.Assignment) int {
	scripts := make(map[int]api.Script, len(a.Scripts))
	for _, s := range a.Scripts {
		scripts[s.ID] = s
	}
	concurrency := min(max(a.Agent.Concurrency, 1), maxConcurrency)
	sem := make(chan struct{}, concurrency)
	var wg sync.WaitGroup
	jobs := 0
	started := time.Now()
	for _, check := range a.Checks {
		s, ok := scripts[check.ScriptID]
		if !ok {
			r.Log.Warn("the assignment has no script for a check", "check_id", check.ID, "script_id", check.ScriptID)
			continue
		}
		for _, target := range check.Targets {
			select {
			case <-ctx.Done():
				wg.Wait()
				return jobs
			case sem <- struct{}{}:
			}
			// A new assignment can move a check or change its script while it waits for a slot.
			// Finish running jobs and use the new assignment for the next round.
			current, polledAt := r.current()
			if current == nil || current.Revision != a.Revision || !r.open(current, polledAt) {
				<-sem
				wg.Wait()
				return jobs
			}
			jobs++
			wg.Add(1)
			go func(job Job) {
				defer wg.Done()
				defer func() { <-sem }()
				if out, ok := r.Exec.Run(ctx, job); ok {
					r.Reporter.Add(out)
				}
			}(Job{Check: check, Script: s, Target: target})
		}
	}
	wg.Wait()
	r.Log.Debug("round done", "runs", jobs, "took", time.Since(started).Round(time.Millisecond))
	return jobs
}

func (r *Runner) roundInterval(a *api.Assignment) time.Duration {
	floor := r.MinRoundInterval
	if floor <= 0 {
		floor = minRoundInterval
	}
	return max(time.Duration(a.Agent.RoundIntervalSeconds)*time.Second, floor)
}
