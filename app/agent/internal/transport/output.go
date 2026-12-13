// Package transport runs a script on the agent host (local) or on a target over SSH, through a jump host
// when the target has one (spec 0023).
package transport

import (
	"errors"
	"sync"
	"time"
)

// MaxOutput is how much of each output stream a run keeps for matching; the rest is dropped.
const MaxOutput = 1 << 20

// Raw is what came back from a run.
type Raw struct {
	ExitCode int
	Stdout   []byte
	Stderr   []byte
	TimedOut bool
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

// limitedBuffer keeps the first MaxOutput bytes written to it and drops the rest.
type limitedBuffer struct {
	mu  sync.Mutex
	buf []byte
}

func (b *limitedBuffer) Write(p []byte) (int, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	if room := MaxOutput - len(b.buf); room > 0 {
		if len(p) > room {
			b.buf = append(b.buf, p[:room]...)
		} else {
			b.buf = append(b.buf, p...)
		}
	}
	return len(p), nil
}

func (b *limitedBuffer) Bytes() []byte {
	b.mu.Lock()
	defer b.mu.Unlock()
	return append([]byte(nil), b.buf...)
}
