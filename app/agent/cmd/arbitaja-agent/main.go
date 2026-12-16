// Command arbitaja-agent runs a competition's scoring checks inside the competition network and reports
// the outcomes to Arbitaja (spec 0023, docs/app/scoring-agents.md, docs/operations/scoring-agent.md).
//
// It only connects out: to Arbitaja over HTTPS, through a web proxy if needed, and to targets over SSH.
// SSH credentials stay in its local configuration and are never sent anywhere.
//
// With -keys-dir it is the Server Built-in Agent (spec 0042): one runner per competition key in the folder,
// with the configuration Arbitaja's backend writes, reloaded when it changes.
package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"log/slog"
	"os"
	"os/signal"
	"os/user"
	"runtime"
	"strconv"
	"syscall"
	"time"

	"github.com/WS-EE/arbitaja/app/agent/internal/api"
	"github.com/WS-EE/arbitaja/app/agent/internal/builtin"
	"github.com/WS-EE/arbitaja/app/agent/internal/config"
	"github.com/WS-EE/arbitaja/app/agent/internal/runner"
	"github.com/WS-EE/arbitaja/app/agent/internal/transport"
)

// version is set at build time: -ldflags "-X main.version=1.0.0".
var version = "dev"

func main() {
	configPath := flag.String("config", "/etc/arbitaja-agent/config.json", "the configuration file")
	check := flag.Bool("check", false, "fetch the assignment once, print what would run, and exit")
	debug := flag.Bool("debug", false, "log every outcome")
	showVersion := flag.Bool("version", false, "print the version and exit")
	keysDir := flag.String("keys-dir", "", "serve every competition with a <competition id>.key file in this folder (the built-in agent)")
	flag.Parse()
	if *showVersion {
		fmt.Println("arbitaja-agent", version)
		return
	}
	level := slog.LevelInfo
	if *debug {
		level = slog.LevelDebug
	}
	log := slog.New(slog.NewTextHandler(os.Stderr, &slog.HandlerOptions{Level: level}))
	var err error
	if *keysDir != "" {
		err = runBuiltin(*configPath, *keysDir, *check, log)
	} else {
		err = run(*configPath, *check, log)
	}
	if err != nil {
		log.Error(err.Error())
		os.Exit(1)
	}
}

func run(configPath string, check bool, log *slog.Logger) error {
	cfg, err := config.Load(configPath)
	if err != nil {
		return err
	}
	key, err := cfg.Key()
	if err != nil {
		return err
	}
	client, err := api.New(api.Options{ServerURL: cfg.ServerURL, Key: key, ProxyURL: cfg.ProxyURL, CAFile: cfg.CAFile, Version: version})
	if err != nil {
		return err
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	if check {
		return printAssignment(ctx, client, cfg)
	}

	exec := &runner.Executor{Config: cfg, Local: &transport.Local{TempDir: cfg.TempDir}}
	policy := transport.Policy(cfg.HostKeyPolicy())
	switch {
	case cfg.KnownHosts != "":
		keys, err := transport.LoadHostKeys(cfg.KnownHosts, policy)
		if err != nil {
			return err
		}
		keys.Warn = log.Warn
		exec.SSH = &transport.SSH{HostKeys: keys}
	case policy == transport.Strict:
		log.Warn("host_key_checking is strict but there is no known_hosts: ssh checks will report error")
	default:
		// accept-new without a file remembers keys until the agent stops; off needs none.
		keys, _ := transport.ParseHostKeys(nil)
		keys.Policy = policy
		exec.SSH = &transport.SSH{HostKeys: keys}
		if policy == transport.AcceptNew {
			log.Warn("no known_hosts in the configuration: learned host keys are forgotten when the agent stops")
		}
	}
	if policy == transport.Off {
		log.Warn("host_key_checking is off: any machine answering at a target's address passes its checks")
	}
	if cfg.LocalUser != "" {
		account, err := lookupAccount(cfg.LocalUser)
		if err != nil {
			return err
		}
		exec.Local.RunAs = account
	}
	r := &runner.Runner{Client: client, Exec: exec, Reporter: runner.NewReporter(client, log), Log: log}
	exec.Now = r.Now
	log.Info("arbitaja-agent started", "version", version, "server", cfg.ServerURL)
	r.Run(ctx)
	log.Info("arbitaja-agent stopped")
	return nil
}

// runBuiltin serves every competition whose key is in keysDir (spec 0042).
func runBuiltin(configPath, keysDir string, check bool, log *slog.Logger) error {
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	if check {
		return checkBuiltin(ctx, configPath, keysDir)
	}
	s := &builtin.Supervisor{ConfigPath: configPath, KeysDir: keysDir, Version: version, Log: log, LocalUser: lookupAccount}
	log.Info("arbitaja-agent started for every competition with a key", "version", version, "keys", keysDir)
	if err := s.Run(ctx); err != nil {
		return err
	}
	log.Info("arbitaja-agent stopped")
	return nil
}

// checkBuiltin prints each competition's assignment and its missing logins.
func checkBuiltin(ctx context.Context, configPath, keysDir string) error {
	cfg, err := config.Load(configPath)
	if err != nil {
		return err
	}
	ids, err := builtin.Competitions(keysDir)
	if err != nil {
		return err
	}
	if len(ids) == 0 {
		return builtin.ErrNoKeys
	}
	var failed []string
	for _, id := range ids {
		fmt.Printf("== competition %s\n", id)
		key, err := builtin.ReadKey(keysDir, id)
		if err == nil {
			var client *api.Client
			client, err = api.New(api.Options{ServerURL: cfg.ServerURL, Key: key, ProxyURL: cfg.ProxyURL, CAFile: cfg.CAFile, Version: version})
			if err == nil {
				err = printAssignment(ctx, client, cfg.ForCompetition(id))
			}
		}
		if err != nil {
			fmt.Printf("! %v\n", err)
			failed = append(failed, id)
		}
	}
	if len(failed) > 0 {
		return fmt.Errorf("couldn't check competitions %v", failed)
	}
	return nil
}

func lookupAccount(name string) (*transport.Account, error) {
	if runtime.GOOS == "windows" {
		return nil, errors.New("local_user isn't supported on Windows; run the agent as an unprivileged user instead")
	}
	u, err := user.Lookup(name)
	if err != nil {
		return nil, fmt.Errorf("local_user: %w", err)
	}
	uid, err1 := strconv.ParseUint(u.Uid, 10, 32)
	gid, err2 := strconv.ParseUint(u.Gid, 10, 32)
	if err1 != nil || err2 != nil {
		return nil, fmt.Errorf("local_user %s has no numeric uid and gid", name)
	}
	if uid == 0 {
		return nil, errors.New("local_user must not be root")
	}
	return &transport.Account{Name: name, UID: uint32(uid), GID: uint32(gid)}, nil
}

func printAssignment(ctx context.Context, client *api.Client, cfg *config.Config) error {
	ctx, cancel := context.WithTimeout(ctx, 30*time.Second)
	defer cancel()
	f, err := client.Assignment(ctx, "")
	if err != nil {
		return err
	}
	a := f.Assignment
	c := a.Competition
	fmt.Printf("Agent %q (id %d) in competition %d, revision %s\n", a.Agent.Name, a.Agent.ID, c.ID, a.Revision)
	fmt.Printf("Scoring open: %v, scores published: %v, closed at: %v\n", c.ScoringOpen, c.ScoresPublished, timeOrDash(c.AgentScoringClosedAt))
	fmt.Printf("Start %v, end %v; clock skew %s\n", timeOrDash(c.StartTime), timeOrDash(c.EndTime), f.ServerTime.Sub(f.LocalTime).Round(time.Millisecond))
	fmt.Printf("Round every %ds, %d at a time\n", a.Agent.RoundIntervalSeconds, a.Agent.Concurrency)
	scripts := map[int]api.Script{}
	for _, s := range a.Scripts {
		scripts[s.ID] = s
	}
	for _, check := range a.Checks {
		s := scripts[check.ScriptID]
		host := check.TargetHost
		if host == "" {
			host = "no target host"
		}
		fmt.Printf("- check %d (criterion %d): %s script %q on %s over %s, %s, %d competitors\n",
			check.ID, check.CriterionID, s.Interpreter, s.Name, host, check.Transport, check.MatchRule, len(check.Targets))
		if check.Transport == "ssh" {
			if missing := cfg.Missing(check.TargetHost, false); missing != "" {
				fmt.Printf("    ! %s\n", missing)
			}
			for _, t := range check.Targets {
				if t.JumpAddress != "" {
					if missing := cfg.Missing(check.TargetHost, true); missing != "" {
						fmt.Printf("    ! %s\n", missing)
					}
					break
				}
			}
		}
		for _, t := range check.Targets {
			via := ""
			if t.JumpAddress != "" {
				via = " via " + t.JumpAddress
			}
			address := t.Address
			if address == "" {
				address = "(ARB_TARGET empty)"
			}
			fmt.Printf("    competitor %d: %s%s\n", t.CompetitorID, address, via)
		}
	}
	return nil
}

func timeOrDash(t *time.Time) string {
	if t == nil {
		return "-"
	}
	return t.Local().Format(time.DateTime)
}
