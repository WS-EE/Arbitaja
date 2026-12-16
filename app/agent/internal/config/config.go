// Package config reads the agent's local configuration: where Arbitaja is, the agent key, an optional web
// proxy, and the SSH logins per target host. None of it is ever sent to Arbitaja (spec 0023).
//
// The Server Built-in Agent (spec 0042, decisions/0037.*) serves every competition from one configuration that
// Arbitaja's backend writes: the server-wide settings at the top, and a section per competition under
// "competitions", applied only by that competition's runner (ForCompetition).
package config

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/url"
	"os"
	"strings"
)

// KeyEnv names the environment variable that may hold the agent key instead of the file.
const KeyEnv = "ARBITAJA_AGENT_KEY"

// Config is the agent's configuration file (JSON).
type Config struct {
	// ServerURL is Arbitaja's API address, the same /api/ the browser uses: https://arbitaja.example/api/
	ServerURL string `json:"server_url"`
	// APIKeyFile holds the agent key. ARBITAJA_AGENT_KEY, when set, takes its place.
	APIKeyFile string `json:"api_key_file"`
	// ProxyURL is a web proxy for reaching Arbitaja. Empty: HTTPS_PROXY and NO_PROXY apply.
	ProxyURL string `json:"proxy_url"`
	// CAFile adds a CA certificate (PEM) for Arbitaja's HTTPS certificate.
	CAFile string `json:"ca_file"`
	// AllowPlainHTTP allows an http:// server URL, for tests, or the built-in agent on the Compose network;
	// the key then travels unencrypted.
	AllowPlainHTTP bool `json:"allow_plain_http"`
	// KnownHosts is the known_hosts file for targets and jump hosts. Under accept-new, learned keys are
	// appended to it (it needn't exist yet); under strict it is required for ssh checks.
	KnownHosts string `json:"known_hosts"`
	// HostKeyChecking is strict, accept-new (the default) or off (decisions/0029.*).
	HostKeyChecking string `json:"host_key_checking"`
	// LocalUser is the user local checks run as when the agent runs as root.
	LocalUser string `json:"local_user"`
	// TempDir is where local scripts are written for the run; default the system's.
	TempDir string `json:"temp_dir"`
	// SSH holds the logins.
	SSH SSH `json:"ssh"`
	// Competitions holds, per competition id, that competition's own logins and host key checking. Only the
	// agent run with -keys-dir reads it (spec 0042); without a section a competition has no logins of its own.
	Competitions map[string]Competition `json:"competitions"`
	// KnownHostsDir (with -keys-dir) holds the learned host keys, known_hosts-<competition id>.
	KnownHostsDir string `json:"known_hosts_dir"`
	// TrustedHostsDir (with -keys-dir) holds host keys entered by hand, known_hosts-<competition id>; they are
	// checked before the learned ones and never written.
	TrustedHostsDir string `json:"trusted_hosts_dir"`
	// ForgetDir (with -keys-dir) holds <competition id> files listing learned host keys to forget, one
	// "<name> <SHA256 fingerprint>" per line.
	ForgetDir string `json:"forget_dir"`

	// prefix is where Missing says the logins are set: empty for a standalone agent's file.
	prefix string
}

// Competition is one competition's section in the built-in agent's configuration.
type Competition struct {
	SSH SSH `json:"ssh"`
	// HostKeyChecking is strict or accept-new; empty takes the server's setting. Off is a server-wide choice only.
	HostKeyChecking string `json:"host_key_checking"`
	// UseServerLogins lets the competition use the server's default logins (ssh at the top), which an admin
	// allows per competition: whoever sets a competition's target addresses could aim them at any machine.
	UseServerLogins bool `json:"use_server_logins"`
}

// SSH holds the logins: Default for every target host, DefaultJump for every jump host, and per target
// host name (as named in Arbitaja) a login, with its own jump host login, that overrides the defaults.
type SSH struct {
	Default     Login           `json:"default"`
	DefaultJump Login           `json:"default_jump"`
	Hosts       map[string]Host `json:"hosts"`
}

// Host is the login for one target host name, and for its jump host.
type Host struct {
	Login
	Jump Login `json:"jump"`
}

// Login is one SSH login. Keys with a passphrase aren't supported; prefer keys to passwords.
type Login struct {
	User          string   `json:"user"`
	Port          int      `json:"port"`
	IdentityFiles []string `json:"identity_files"`
	PasswordFile  string   `json:"password_file"`
}

// Load reads and checks a configuration file.
func Load(path string) (*Config, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	var c Config
	decoder := json.NewDecoder(bytes.NewReader(data))
	decoder.DisallowUnknownFields()
	if err := decoder.Decode(&c); err != nil {
		return nil, fmt.Errorf("%s: %w", path, err)
	}
	// Decode reads one value: a pasted second object or stray characters after it must not load silently.
	if err := decoder.Decode(&json.RawMessage{}); !errors.Is(err, io.EOF) {
		return nil, fmt.Errorf("%s: unexpected data after the configuration", path)
	}
	if err := c.Validate(); err != nil {
		return nil, fmt.Errorf("%s: %w", path, err)
	}
	return &c, nil
}

// Validate checks the settings that don't need the network.
func (c *Config) Validate() error {
	u, err := url.Parse(c.ServerURL)
	if err != nil || u.Host == "" {
		return errors.New("server_url must be Arbitaja's API address, such as https://arbitaja.example/api/")
	}
	if u.Scheme != "https" && !(u.Scheme == "http" && c.AllowPlainHTTP) {
		return errors.New("server_url must use https (allow_plain_http allows http, for tests, or the built-in agent on the Compose network)")
	}
	if c.ProxyURL != "" {
		if p, err := url.Parse(c.ProxyURL); err != nil || p.Host == "" {
			return errors.New("proxy_url must be a URL such as http://proxy.example:3128")
		}
	}
	switch c.HostKeyChecking {
	case "", "strict", "accept-new", "off":
	default:
		return errors.New("host_key_checking must be strict, accept-new or off")
	}
	if err := c.SSH.validate("ssh"); err != nil {
		return err
	}
	for id, comp := range c.Competitions {
		if id == "" || strings.Trim(id, "0123456789") != "" {
			return fmt.Errorf("competitions: %q is not a competition id", id)
		}
		switch comp.HostKeyChecking {
		case "", "strict", "accept-new":
		default:
			return fmt.Errorf("competitions.%s.host_key_checking must be strict or accept-new", id)
		}
		if err := comp.SSH.validate("competitions." + id + ".ssh"); err != nil {
			return err
		}
	}
	return nil
}

func (s SSH) validate(where string) error {
	if s.Default.Port < 0 || s.Default.Port > 65535 {
		return fmt.Errorf("%s.default: port out of range", where)
	}
	if s.DefaultJump.Port < 0 || s.DefaultJump.Port > 65535 {
		return fmt.Errorf("%s.default_jump: port out of range", where)
	}
	for name, h := range s.Hosts {
		for _, l := range []Login{h.Login, h.Jump} {
			if l.Port < 0 || l.Port > 65535 {
				return fmt.Errorf("%s.hosts.%s: port out of range", where, name)
			}
		}
	}
	return nil
}

// ForCompetition is the configuration one competition's runner uses: the server's settings, with the logins
// merged from least to most specific as the server's default (only with use_server_logins) < the
// competition's default < the target host's own. The server's per-host logins count only with
// use_server_logins too. The result has no competitions: one competition's section never reaches another.
func (c *Config) ForCompetition(id string) *Config {
	comp := c.Competitions[id]
	out := *c
	out.Competitions = nil
	out.prefix = "competitions." + id + "."
	var base SSH
	if comp.UseServerLogins {
		base = c.SSH
	}
	out.SSH = SSH{
		Default:     merge(base.Default, comp.SSH.Default),
		DefaultJump: merge(base.DefaultJump, comp.SSH.DefaultJump),
		Hosts:       map[string]Host{},
	}
	for name, h := range base.Hosts {
		out.SSH.Hosts[name] = h
	}
	for name, h := range comp.SSH.Hosts {
		b := out.SSH.Hosts[name]
		out.SSH.Hosts[name] = Host{Login: merge(b.Login, h.Login), Jump: merge(b.Jump, h.Jump)}
	}
	if comp.HostKeyChecking != "" {
		out.HostKeyChecking = comp.HostKeyChecking
	}
	return &out
}

// Key reads the agent key: ARBITAJA_AGENT_KEY, else the key file.
func (c *Config) Key() (string, error) {
	if key := strings.TrimSpace(os.Getenv(KeyEnv)); key != "" {
		return key, nil
	}
	if c.APIKeyFile == "" {
		return "", fmt.Errorf("no agent key: set %s or api_key_file", KeyEnv)
	}
	data, err := os.ReadFile(c.APIKeyFile)
	if err != nil {
		return "", fmt.Errorf("reading the agent key: %w", err)
	}
	key := strings.TrimSpace(string(data))
	if key == "" {
		return "", fmt.Errorf("the key file %s is empty", c.APIKeyFile)
	}
	return key, nil
}

// HostKeyPolicy is the host key checking mode; accept-new when unset.
func (c *Config) HostKeyPolicy() string {
	if c.HostKeyChecking == "" {
		return "accept-new"
	}
	return c.HostKeyChecking
}

// TargetLogin is the login for a target host name: its own settings over the defaults.
func (c *Config) TargetLogin(hostName string) Login {
	return merge(c.SSH.Default, c.SSH.Hosts[hostName].Login)
}

// JumpLogin is the login for the jump host of a target host name.
func (c *Config) JumpLogin(hostName string) Login {
	return merge(c.SSH.DefaultJump, c.SSH.Hosts[hostName].Jump)
}

// Missing says what a target host's login (or its jump host's) lacks, naming the settings to fill in; empty
// when it has a user and a key or password file.
func (c *Config) Missing(hostName string, jump bool) string {
	l, where, own := c.TargetLogin(hostName), c.prefix+"ssh.default", c.prefix+"ssh.hosts."+hostName
	if jump {
		l, where, own = c.JumpLogin(hostName), c.prefix+"ssh.default_jump", c.prefix+"ssh.hosts."+hostName+".jump"
	}
	var lacks []string
	if l.User == "" {
		lacks = append(lacks, "user")
	}
	if len(l.IdentityFiles) == 0 && l.PasswordFile == "" {
		lacks = append(lacks, "identity_files or password_file")
	}
	if len(lacks) == 0 {
		return ""
	}
	return fmt.Sprintf("no %s for %s: set it in %s or %s", strings.Join(lacks, " and "), describe(hostName, jump), where, own)
}

func describe(hostName string, jump bool) string {
	if jump {
		return "the jump host of target host " + hostName
	}
	return "target host " + hostName
}

func merge(base, over Login) Login {
	if over.User != "" {
		base.User = over.User
	}
	if over.Port != 0 {
		base.Port = over.Port
	}
	if len(over.IdentityFiles) > 0 {
		base.IdentityFiles = over.IdentityFiles
	}
	if over.PasswordFile != "" {
		base.PasswordFile = over.PasswordFile
	}
	return base
}

// Password reads a login's password file, if it has one.
func (l Login) Password() (string, error) {
	if l.PasswordFile == "" {
		return "", nil
	}
	data, err := os.ReadFile(l.PasswordFile)
	if err != nil {
		return "", fmt.Errorf("reading the SSH password: %w", err)
	}
	return strings.TrimRight(string(data), "\r\n"), nil
}
