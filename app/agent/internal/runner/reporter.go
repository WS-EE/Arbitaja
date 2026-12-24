package runner

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"strings"
	"time"

	"github.com/WS-EE/arbitaja/app/agent/internal/api"
)

// maxPending caps the outcomes kept while Arbitaja can't be reached; the oldest go first.
const maxPending = 10000

// Reporter sends outcomes in batches of at most 100, as runs finish, and retries while Arbitaja can't be
// reached.
type Reporter struct {
	Client     *api.Client
	Log        *slog.Logger
	FlushEvery time.Duration

	in   chan api.Outcome
	done chan struct{}
}

// NewReporter makes a Reporter; start it with Run.
func NewReporter(client *api.Client, log *slog.Logger) *Reporter {
	return &Reporter{Client: client, Log: log, FlushEvery: 2 * time.Second, in: make(chan api.Outcome, 1000), done: make(chan struct{})}
}

// Add queues an outcome.
func (r *Reporter) Add(o api.Outcome) { r.in <- o }

// Done is closed when Run has returned.
func (r *Reporter) Done() <-chan struct{} { return r.done }

// Run sends outcomes until ctx ends, then tries once more to send what is left.
func (r *Reporter) Run(ctx context.Context) {
	defer close(r.done)
	var pending []api.Outcome
	ticker := time.NewTicker(r.FlushEvery)
	defer ticker.Stop()
	backoff := time.Duration(0)
	var retryAt time.Time
	flush := func(ctx context.Context) {
		if len(pending) == 0 || time.Now().Before(retryAt) {
			return
		}
		var err error
		pending, err = r.send(ctx, pending)
		if err != nil {
			backoff = min(max(2*backoff, 2*time.Second), time.Minute)
			retryAt = time.Now().Add(backoff)
			r.Log.Warn("couldn't report outcomes; retrying", "pending", len(pending), "retry_in", backoff, "error", err)
			return
		}
		backoff, retryAt = 0, time.Time{}
	}
	for {
		select {
		case o := <-r.in:
			pending = append(pending, o)
			if len(pending) > maxPending {
				r.Log.Warn("too many unreported outcomes; dropping the oldest", "dropped", len(pending)-maxPending)
				pending = pending[len(pending)-maxPending:]
			}
			if len(pending) >= api.MaxBatch {
				flush(ctx)
			}
		case <-ticker.C:
			flush(ctx)
		case <-ctx.Done():
			for {
				select {
				case o := <-r.in:
					pending = append(pending, o)
					continue
				default:
				}
				break
			}
			final, cancel := context.WithTimeout(context.Background(), 10*time.Second)
			retryAt = time.Time{}
			flush(final)
			cancel()
			if len(pending) > 0 {
				r.Log.Warn("stopped with unreported outcomes", "count", len(pending))
			}
			return
		}
	}
}

// send reports the pending outcomes in batches and returns those still unsent.
func (r *Reporter) send(ctx context.Context, pending []api.Outcome) ([]api.Outcome, error) {
	limit := api.MaxBatch
	for len(pending) > 0 {
		n := min(len(pending), limit)
		results, err := r.Client.Report(ctx, pending[:n])
		if err != nil {
			var status *api.StatusError
			if !errors.As(err, &status) {
				return pending, err
			}
			switch status.Code {
			case http.StatusRequestEntityTooLarge:
				// JSON escaping can push a valid batch over a proxy's byte limit.
				if n > 1 {
					limit = n / 2
					continue
				}
				r.Log.Error("dropping outcome rejected as too large", "run_id", pending[0].RunID, "status", status.Code)
			case http.StatusBadRequest:
				// Arbitaja refused the batch as a whole; sending it again won't help.
				r.Log.Error("Arbitaja refused a batch of outcomes", "count", n, "error", err)
			default:
				return pending, err
			}
		}
		for _, res := range results {
			if strings.EqualFold(res.Status, "refused") {
				r.Log.Warn("outcome refused", "run_id", res.RunID, "message", res.Message)
			} else {
				r.Log.Debug("outcome reported", "run_id", res.RunID, "status", res.Status, "message", res.Message)
			}
		}
		pending = pending[n:]
	}
	return pending, nil
}
