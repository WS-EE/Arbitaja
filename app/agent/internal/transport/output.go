// Package transport runs a script on the agent host (local) or on a target over SSH, through a jump host
// when the target has one (spec 0023).
package transport

import (
	"errors"
	"sync"
	"time"
)

// MaxOutput limits the bytes kept per stream. An observer can read stdout as it arrives.
const MaxOutput = 1 << 20

// Raw is what came back from a run.
type Raw struct {
	ExitCode        int
	Stdout          []byte
	StdoutTruncated bool
	Stderr          []byte
	TimedOut        bool
	// Duration is the time the script ran, without connecting.
	Duration time.Duration
}

// ErrCannotRun marks a failure to run the script at all: a connection, a login, a host key or a missing
// interpreter. The agent reports it as the outcome "error", which changes no score.
var ErrCannotRun = errors.New("the check couldn't run")

type cannotRun struct{ msg string }

func (e cannotRun) Error() string        { return e.msg }
func (e cannotRun) Is(target error) bool { return target == ErrCannotRun }

// CannotRun wraps a message as ErrCannotRun.
func CannotRun(msg string) error { return cannotRun{msg} }

// limitedBuffer passes all bytes to the observer and keeps only the first MaxOutput bytes.
type limitedBuffer struct {
	mu        sync.Mutex
	buf       []byte
	observe   func([]byte)
	truncated bool
}

func (b *limitedBuffer) Write(p []byte) (int, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	if b.observe != nil {
		b.observe(p)
	}
	n := min(len(p), MaxOutput-len(b.buf))
	b.buf = append(b.buf, p[:n]...)
	b.truncated = b.truncated || n < len(p)
	return len(p), nil
}

func (b *limitedBuffer) snapshot() ([]byte, bool) {
	b.mu.Lock()
	defer b.mu.Unlock()
	return append([]byte(nil), b.buf...), b.truncated
}

func output(stdout, stderr *limitedBuffer, started time.Time) Raw {
	raw := Raw{Duration: time.Since(started)}
	raw.Stdout, raw.StdoutTruncated = stdout.snapshot()
	raw.Stderr, _ = stderr.snapshot()
	return raw
}
