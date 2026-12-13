// Package api talks to Arbitaja's agent API: GET /v2/scoring/agent/assignment and
// POST /v2/scoring/agent/outcomes, with the agent key in X-API-KEY (docs/app/scoring-agents.md).
package api

import "time"

// Assignment is what the agent should run, as Arbitaja sends it.
type Assignment struct {
	Revision    string      `json:"revision"`
	ServerTime  time.Time   `json:"server_time"`
	Competition Competition `json:"competition"`
	Agent       Agent       `json:"agent"`
	Scripts     []Script    `json:"scripts"`
	Checks      []Check     `json:"checks"`
}

// Competition holds the times that decide when rounds run.
type Competition struct {
	ID                   int        `json:"id"`
	StartTime            *time.Time `json:"start_time"`
	EndTime              *time.Time `json:"end_time"`
	AgentScoringClosedAt *time.Time `json:"agent_scoring_closed_at"`
	ScoresPublished      bool       `json:"scores_published"`
	ScoringOpen          bool       `json:"scoring_open"`
}

// Agent holds the agent's own settings from Arbitaja.
type Agent struct {
	ID                   int    `json:"id"`
	Name                 string `json:"name"`
	RoundIntervalSeconds int    `json:"round_interval_seconds"`
	Concurrency          int    `json:"concurrency"`
}

// Script is a check script.
type Script struct {
	ID          int    `json:"id"`
	Name        string `json:"name"`
	Interpreter string `json:"interpreter"`
	Body        string `json:"body"`
	SHA256      string `json:"sha256"`
}

// Check is one check and the competitors it runs for.
type Check struct {
	ID             int      `json:"id"`
	CriterionID    int      `json:"criterion_id"`
	ScriptID       int      `json:"script_id"`
	TargetHost     string   `json:"target_host"` // empty (null) for a local check without a target host
	Transport      string   `json:"transport"`
	MatchRule      string   `json:"match_rule"`
	TimeoutSeconds int      `json:"timeout_seconds"`
	Args           string   `json:"args"`
	Targets        []Target `json:"targets"`
}

// Target is one competitor's filled-in values for a check.
type Target struct {
	CompetitorID   int               `json:"competitor_id"`
	Variables      map[string]string `json:"variables"`
	Address        string            `json:"address"` // empty (null) without a target host
	JumpAddress    string            `json:"jump_address"`
	ExpectedOutput string            `json:"expected_output"`
	Pattern        string            `json:"pattern"`
}

// Outcome is one finished run.
type Outcome struct {
	RunID        string    `json:"run_id"`
	CheckID      int       `json:"check_id"`
	CompetitorID int       `json:"competitor_id"`
	StartedAt    time.Time `json:"started_at"`
	DurationMs   int       `json:"duration_ms"`
	Outcome      string    `json:"outcome"`
	Stdout       string    `json:"stdout"`
	Stderr       string    `json:"stderr"`
}

// OutcomeResult is Arbitaja's answer for one outcome: recorded, unchanged, held or refused.
type OutcomeResult struct {
	RunID   string `json:"run_id"`
	Status  string `json:"status"`
	Message string `json:"message"`
}

// MaxBatch is the most outcomes one report may carry.
const MaxBatch = 100
