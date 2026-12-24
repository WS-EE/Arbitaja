// Package builtin runs the agent for many competitions at once: the Server Built-in Agent (spec 0042,
// decisions/0037.*). Arbitaja's backend writes one agent key per competition to a folder and the
// configuration to a file; the supervisor runs one runner, with its own API client and key, per key file,
// and applies configuration changes from the next run, without a restart.
package builtin

import (
	"bytes"
	"context"
	"crypto/sha256"
	"errors"
	"fmt"
	"io/fs"
	"log/slog"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"

	"github.com/WS-EE/arbitaja/app/agent/internal/api"
	"github.com/WS-EE/arbitaja/app/agent/internal/config"
	"github.com/WS-EE/arbitaja/app/agent/internal/runner"
	"github.com/WS-EE/arbitaja/app/agent/internal/transport"
)

const (
	defaultKeysInterval   = 30 * time.Second
	defaultConfigInterval = 5 * time.Second
	keySuffix             = ".key"
)

// Supervisor watches the keys folder and the configuration file.
type Supervisor struct {
	ConfigPath string
	KeysDir    string
	Version    string
	Log        *slog.Logger
	// LocalUser looks up config's local_user; nil runs local scripts as the agent's own user.
	LocalUser func(name string) (*transport.Account, error)
	// KeysInterval is how often the keys folder is listed; default 30 seconds, the poll interval.
	KeysInterval time.Duration
	// ConfigInterval is how often the configuration and the host key files are read again; default 5 seconds.
	ConfigInterval time.Duration
	// PollInterval and MinRoundInterval are passed to the runners (for tests); zero keeps their defaults.
	PollInterval     time.Duration
	MinRoundInterval time.Duration

	cfg     *config.Config
	cfgSum  [32]byte
	runAs   *transport.Account
	owner   *[2]int
	runners map[string]*competitionRunner
}

type competitionRunner struct {
	id       string
	keySum   [32]byte
	cancel   context.CancelFunc
	done     chan struct{}
	exec     *runner.Executor
	runner   *runner.Runner
	keys     *transport.HostKeys
	filesSum [32]byte // the trusted and forget files, as last applied
	log      *slog.Logger
}

// Run works until ctx ends, then stops every runner.
func (s *Supervisor) Run(ctx context.Context) error {
	s.defaults()
	if err := s.waitForConfig(ctx); err != nil || ctx.Err() != nil {
		return err
	}
	s.owner = keysOwner(s.KeysDir)
	s.prepareStateDir()
	s.syncKeys(ctx)
	keys := time.NewTicker(s.KeysInterval)
	defer keys.Stop()
	conf := time.NewTicker(s.ConfigInterval)
	defer conf.Stop()
	for {
		select {
		case <-ctx.Done():
			s.stopAll()
			return nil
		case <-keys.C:
			s.syncKeys(ctx)
		case <-conf.C:
			s.reloadConfig(ctx)
			for _, r := range s.runners {
				s.refreshFiles(r, false)
			}
		}
	}
}

// waitForConfig loads the configuration, waiting while its file doesn't exist yet: the backend writes it once
// it has started, which can be after the agent's container starts. A configuration that exists but doesn't load
// is an error. Returns nil without a configuration when ctx ends first.
func (s *Supervisor) waitForConfig(ctx context.Context) error {
	tick := time.NewTicker(s.ConfigInterval)
	defer tick.Stop()
	waiting := false
	for {
		err := s.loadConfig()
		if err == nil || !errors.Is(err, fs.ErrNotExist) {
			return err
		}
		if !waiting {
			s.Log.Info("waiting for the configuration Arbitaja's backend writes", "config", s.ConfigPath)
			waiting = true
		}
		select {
		case <-ctx.Done():
			return nil
		case <-tick.C:
		}
	}
}

// prepareStateDir makes the folder of learned host keys private: only the agent and, when it runs as root,
// the backend's user (the keys folder's owner) may open it, never the user local scripts run as.
func (s *Supervisor) prepareStateDir() {
	dir := s.cfg.KnownHostsDir
	if dir == "" {
		return
	}
	if err := os.MkdirAll(dir, 0o700); err != nil {
		s.Log.Warn("can't create the folder of learned host keys", "dir", dir, "error", err)
		return
	}
	// Only when needed, and before the chown: root without CAP_FOWNER can't change the mode of a folder it
	// doesn't own, such as one the image already gives the backend's user, mode 0700.
	if info, err := os.Stat(dir); err != nil || info.Mode().Perm() != 0o700 {
		if err := os.Chmod(dir, 0o700); err != nil {
			s.Log.Warn("can't make the folder of learned host keys private", "dir", dir, "error", err)
		}
	}
	if s.owner != nil {
		if err := os.Chown(dir, s.owner[0], s.owner[1]); err != nil {
			s.Log.Warn("can't give the folder of learned host keys to the backend's user", "dir", dir, "error", err)
		}
	}
}

func (s *Supervisor) defaults() {
	if s.KeysInterval <= 0 {
		s.KeysInterval = defaultKeysInterval
	}
	if s.ConfigInterval <= 0 {
		s.ConfigInterval = defaultConfigInterval
	}
	if s.runners == nil {
		s.runners = map[string]*competitionRunner{}
	}
}

// Competitions lists the competition ids the keys folder holds a key for, sorted by number.
func Competitions(keysDir string) ([]string, error) {
	entries, err := os.ReadDir(keysDir)
	if err != nil {
		return nil, err
	}
	var ids []string
	for _, e := range entries {
		name := e.Name()
		id, ok := strings.CutSuffix(name, keySuffix)
		if !ok || e.IsDir() || id == "" || strings.Trim(id, "0123456789") != "" {
			continue
		}
		ids = append(ids, id)
	}
	sort.Slice(ids, func(i, j int) bool {
		if len(ids[i]) != len(ids[j]) {
			return len(ids[i]) < len(ids[j])
		}
		return ids[i] < ids[j]
	})
	return ids, nil
}

// ReadKey reads a competition's key file.
func ReadKey(keysDir, id string) (string, error) {
	data, err := os.ReadFile(filepath.Join(keysDir, id+keySuffix))
	if err != nil {
		return "", err
	}
	key := strings.TrimSpace(string(data))
	if key == "" {
		return "", fmt.Errorf("the key file of competition %s is empty", id)
	}
	return key, nil
}

func (s *Supervisor) loadConfig() error {
	data, err := os.ReadFile(s.ConfigPath)
	if err != nil {
		return err
	}
	cfg, err := config.Load(s.ConfigPath)
	if err != nil {
		return err
	}
	var runAs *transport.Account
	if cfg.LocalUser != "" && s.LocalUser != nil {
		if runAs, err = s.LocalUser(cfg.LocalUser); err != nil {
			return err
		}
	}
	s.cfg, s.cfgSum, s.runAs = cfg, sha256.Sum256(data), runAs
	return nil
}

// reloadConfig applies a changed configuration to every runner; one that doesn't load keeps the previous one.
func (s *Supervisor) reloadConfig(ctx context.Context) {
	data, err := os.ReadFile(s.ConfigPath)
	if err != nil || sha256.Sum256(data) == s.cfgSum {
		return
	}
	previous := s.cfg
	if err := s.loadConfig(); err != nil {
		// Remember the broken content, so the error is logged once, not on every tick.
		s.cfgSum = sha256.Sum256(data)
		s.Log.Error("the changed configuration doesn't load; keeping the previous one", "error", err)
		return
	}
	s.Log.Info("configuration reloaded")
	connection := previous.ServerURL != s.cfg.ServerURL || previous.ProxyURL != s.cfg.ProxyURL ||
		previous.CAFile != s.cfg.CAFile || previous.AllowPlainHTTP != s.cfg.AllowPlainHTTP
	for id, r := range s.runners {
		if connection {
			// The API client is built once per runner: a new server address needs new runners.
			s.stop(r)
			delete(s.runners, id)
			continue
		}
		s.refreshFiles(r, true)
	}
	if connection {
		s.syncKeys(ctx)
	}
}

// syncKeys starts a runner per new key file, stops the runner of a removed one and restarts the runner of a
// changed one with its new key.
func (s *Supervisor) syncKeys(ctx context.Context) {
	ids, err := Competitions(s.KeysDir)
	if err != nil {
		s.Log.Error("can't list the agent keys", "dir", s.KeysDir, "error", err)
		return
	}
	present := map[string]bool{}
	for _, id := range ids {
		present[id] = true
		key, err := ReadKey(s.KeysDir, id)
		if err != nil {
			s.Log.Warn("can't read an agent key", "competition", id, "error", err)
			continue
		}
		sum := sha256.Sum256([]byte(key))
		if r, ok := s.runners[id]; ok {
			if r.keySum == sum {
				continue
			}
			r.log.Info("the agent key changed: restarting with the new key")
			s.stop(r)
			delete(s.runners, id)
		}
		r, err := s.start(ctx, id, key)
		if err != nil {
			s.Log.Error("can't start a competition", "competition", id, "error", err)
			continue
		}
		r.keySum = sum
		s.runners[id] = r
	}
	for id, r := range s.runners {
		if !present[id] {
			r.log.Info("the agent key was removed: stopping")
			s.stop(r)
			delete(s.runners, id)
		}
	}
}

func (s *Supervisor) start(ctx context.Context, id, key string) (*competitionRunner, error) {
	client, err := api.New(api.Options{ServerURL: s.cfg.ServerURL, Key: key, ProxyURL: s.cfg.ProxyURL,
		CAFile: s.cfg.CAFile, Version: s.Version})
	if err != nil {
		return nil, err
	}
	log := s.Log.With("competition", id)
	r := &competitionRunner{id: id, exec: &runner.Executor{}, log: log, done: make(chan struct{})}
	s.refreshFiles(r, true)
	r.runner = &runner.Runner{Client: client, Exec: r.exec, Reporter: runner.NewReporter(client, log), Log: log,
		PollInterval: s.PollInterval, MinRoundInterval: s.MinRoundInterval}
	r.exec.Now = r.runner.Now
	runCtx, cancel := context.WithCancel(ctx)
	r.cancel = cancel
	log.Info("serving the competition")
	go func() {
		defer close(r.done)
		r.runner.Run(runCtx)
	}()
	return r, nil
}

// stop ends a runner and waits for it; runs in flight aren't reported, as at shutdown.
func (s *Supervisor) stop(r *competitionRunner) {
	r.cancel()
	<-r.done
}

func (s *Supervisor) stopAll() {
	for id, r := range s.runners {
		s.stop(r)
		delete(s.runners, id)
	}
}

// refreshFiles applies the competition's forget file to its learned host keys, and rebuilds its executor when
// the configuration (force), the hand-entered host keys or the forget file changed.
func (s *Supervisor) refreshFiles(r *competitionRunner, force bool) {
	trusted, learned, forget := s.paths(r.id)
	forgetData, forgetErr := readOptional(forget)
	trustedData, trustedErr := readOptional(trusted)
	err := errors.Join(forgetErr, trustedErr)
	sum := sha256.Sum256(append(append(append([]byte{}, forgetData...), 0), trustedData...))
	if err == nil && !force && sum == r.filesSum {
		return
	}
	cfg := s.cfg.ForCompetition(r.id)
	policy := transport.Policy(cfg.HostKeyPolicy())
	local := &transport.Local{TempDir: cfg.TempDir, RunAs: s.runAs}
	if err == nil {
		err = s.updateHostKeys(r, learned, policy, trustedData, forgetData)
	}
	if err != nil {
		// Stop SSH checks until the files can be applied. Retry on the next tick.
		r.log.Error("cannot update host keys", "error", err)
		r.exec.Update(cfg, nil, local)
		r.filesSum = [32]byte{}
		return
	}
	if policy == transport.Off {
		r.log.Warn("host_key_checking is off: any machine answering at a target's address passes its checks")
	}
	r.exec.Update(cfg, &transport.SSH{HostKeys: r.keys}, local)
	r.filesSum = sum
}

func readOptional(path string) ([]byte, error) {
	data, err := os.ReadFile(path)
	if os.IsNotExist(err) {
		return nil, nil
	}
	return data, err
}

func (s *Supervisor) updateHostKeys(r *competitionRunner, learned string, policy transport.Policy, trusted, forget []byte) error {
	if r.keys == nil || r.keys.Path != learned {
		keys, err := transport.LoadHostKeys(learned, transport.AcceptNew)
		if err != nil {
			return err
		}
		keys.Owner, keys.Warn = s.owner, r.log.Warn
		r.keys = keys
	}
	// A new request may arrive before the backend removes an acknowledged request.
	// Copy the entire list for the backend, but only apply pending removals.
	var pending map[string][]string
	var acknowledgement string
	if learned != "" {
		path := filepath.Join(s.cfg.KnownHostsDir, "forget-applied-"+r.id)
		applied, err := readOptional(path)
		if err != nil {
			return err
		}
		if !bytes.Equal(applied, forget) {
			acknowledgement = path
			pending = transport.PendingForget(forget, applied)
		}
	}
	removed, err := r.keys.Update(trusted, policy, pending)
	if err != nil {
		return err
	}
	if removed > 0 {
		r.log.Info("forgot learned host keys", "count", removed)
	}
	if acknowledgement != "" {
		return s.markForgotten(acknowledgement, forget)
	}
	return nil
}

func (s *Supervisor) markForgotten(path string, forgetData []byte) error {
	if len(forgetData) == 0 {
		if err := os.Remove(path); err != nil && !os.IsNotExist(err) {
			return err
		}
		return nil
	}
	tmp := path + ".tmp"
	err := os.WriteFile(tmp, forgetData, 0o600)
	if err == nil && s.owner != nil {
		err = os.Chown(tmp, s.owner[0], s.owner[1])
	}
	if err == nil {
		err = os.Rename(tmp, path)
	}
	if err != nil {
		os.Remove(tmp)
	}
	return err
}

// paths are a competition's hand-entered host keys, learned host keys and forget file; empty when not set.
func (s *Supervisor) paths(id string) (trusted, learned, forget string) {
	name := "known_hosts-" + id
	if s.cfg.TrustedHostsDir != "" {
		trusted = filepath.Join(s.cfg.TrustedHostsDir, name)
	}
	if s.cfg.KnownHostsDir != "" {
		learned = filepath.Join(s.cfg.KnownHostsDir, name)
	}
	if s.cfg.ForgetDir != "" {
		forget = filepath.Join(s.cfg.ForgetDir, id)
	}
	return trusted, learned, forget
}

// ErrNoKeys says the keys folder holds no key yet (for -check).
var ErrNoKeys = errors.New("the keys folder holds no agent key yet")
