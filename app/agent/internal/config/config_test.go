package config

import (
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"testing"
)

func write(t *testing.T, name, content string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), name)
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

func TestLoadAndMergeLogins(t *testing.T) {
	path := write(t, "config.json", `{
		"server_url": "https://arbitaja.example/api/",
		"api_key_file": "/run/secrets/key",
		"known_hosts": "/etc/arbitaja-agent/known_hosts",
		"ssh": {
			"default": {"user": "root", "identity_files": ["/keys/id_default"]},
			"default_jump": {"user": "jump", "port": 2222},
			"hosts": {"dc1": {"user": "Administrator", "password_file": "/keys/dc1", "jump": {"identity_files": ["/keys/id_jump"]}}}
		}
	}`)
	c, err := Load(path)
	if err != nil {
		t.Fatal(err)
	}
	if got := c.TargetLogin("web"); !reflect.DeepEqual(got, Login{User: "root", IdentityFiles: []string{"/keys/id_default"}}) {
		t.Fatalf("web login = %+v", got)
	}
	if got := c.TargetLogin("dc1"); got.User != "Administrator" || got.PasswordFile != "/keys/dc1" || got.IdentityFiles[0] != "/keys/id_default" {
		t.Fatalf("dc1 login = %+v", got)
	}
	if got := c.JumpLogin("dc1"); got.User != "jump" || got.Port != 2222 || got.IdentityFiles[0] != "/keys/id_jump" {
		t.Fatalf("dc1 jump login = %+v", got)
	}
}

func TestValidate(t *testing.T) {
	bad := map[string]string{
		"plain http":    `{"server_url": "http://arbitaja.example/api/"}`,
		"no url":        `{}`,
		"unknown field": `{"server_url": "https://a/api/", "api_key": "arb_x"}`,
		"bad proxy":     `{"server_url": "https://a/api/", "proxy_url": "::"}`,
		"bad host keys": `{"server_url": "https://a/api/", "host_key_checking": "yes"}`,
		"default port":  `{"server_url": "https://a/api/", "ssh": {"default": {"port": 70000}}}`,
		"jump port":     `{"server_url": "https://a/api/", "ssh": {"default_jump": {"port": -1}}}`,
		"second object": `{"server_url": "https://a/api/"} {"server_url": "https://b/api/"}`,
		"stray text":    `{"server_url": "https://a/api/"} x`,
	}
	for name, content := range bad {
		if _, err := Load(write(t, "c.json", content)); err == nil {
			t.Fatalf("%s: want an error", name)
		}
	}
	c, err := Load(write(t, "c.json", `{"server_url": "http://localhost:8080/", "allow_plain_http": true}`))
	if err != nil {
		t.Fatal(err)
	}
	if c.HostKeyPolicy() != "accept-new" {
		t.Errorf("default host_key_checking = %q", c.HostKeyPolicy())
	}
}

func TestKeyFromEnvironmentOrFile(t *testing.T) {
	c := &Config{APIKeyFile: write(t, "key", "arb_file\n")}
	t.Setenv(KeyEnv, "")
	if key, err := c.Key(); err != nil || key != "arb_file" {
		t.Fatalf("key %q, err %v", key, err)
	}
	t.Setenv(KeyEnv, "arb_env")
	if key, _ := c.Key(); key != "arb_env" {
		t.Fatalf("key %q, want the environment's", key)
	}
}

func TestMissingNamesTheSettingsToFill(t *testing.T) {
	c := &Config{SSH: SSH{
		Default: Login{IdentityFiles: []string{"/k"}},
		Hosts:   map[string]Host{"web": {Login: Login{User: "root"}, Jump: Login{User: "jump"}}},
	}}
	if got := c.Missing("web", false); got != "" {
		t.Errorf("web: %q", got)
	}
	if got := c.Missing("db", false); got != "no user for target host db: set it in ssh.default or ssh.hosts.db" {
		t.Errorf("db: %q", got)
	}
	if got := c.Missing("web", true); got != "no identity_files or password_file for the jump host of target host web: set it in ssh.default_jump or ssh.hosts.web.jump" {
		t.Errorf("web jump: %q", got)
	}
}

func TestStartUpErrorsNameTheProblem(t *testing.T) {
	_, err := Load(write(t, "c.json", `{"server_url": "https://a/api/", "ssh": {"default": {"port": 70000}}}`))
	if err == nil || !strings.HasSuffix(err.Error(), "ssh.default: port out of range") {
		t.Fatalf("default port: %v", err)
	}
	_, err = Load(write(t, "c.json", `{"server_url": "https://a/api/"}`+"\n}\n"))
	if err == nil || !strings.HasSuffix(err.Error(), "unexpected data after the configuration") {
		t.Fatalf("trailing data: %v", err)
	}
	if _, err := Load(write(t, "c.json", "{\"server_url\": \"https://a/api/\"}\n\n  \t\n")); err != nil {
		t.Fatalf("trailing white space: %v", err)
	}
}

// Spec 0042: a competition's section reaches only that competition, and the server's logins only the
// competitions allowed to use them.
func TestForCompetitionMergesServerCompetitionAndHost(t *testing.T) {
	path := write(t, "config.json", `{
		"server_url": "http://frontend:8080/api/", "allow_plain_http": true, "host_key_checking": "off",
		"ssh": {"default": {"user": "root", "port": 2200, "identity_files": ["/secrets/server"]},
		        "default_jump": {"user": "jump", "password_file": "/secrets/jump"}},
		"competitions": {
			"1": {"use_server_logins": true, "host_key_checking": "strict",
			      "ssh": {"default": {"user": "admin"}, "hosts": {"dc1": {"password_file": "/secrets/dc1", "jump": {"port": 2222}}}}},
			"2": {"ssh": {"default": {"user": "own", "identity_files": ["/secrets/own"]}}}
		}
	}`)
	c, err := Load(path)
	if err != nil {
		t.Fatal(err)
	}
	one := c.ForCompetition("1")
	if got := one.TargetLogin("web"); !reflect.DeepEqual(got, Login{User: "admin", Port: 2200, IdentityFiles: []string{"/secrets/server"}}) {
		t.Errorf("1 web = %+v", got)
	}
	if got := one.TargetLogin("dc1"); got.User != "admin" || got.PasswordFile != "/secrets/dc1" || got.IdentityFiles[0] != "/secrets/server" {
		t.Errorf("1 dc1 = %+v", got)
	}
	if got := one.JumpLogin("dc1"); got.User != "jump" || got.Port != 2222 || got.PasswordFile != "/secrets/jump" {
		t.Errorf("1 dc1 jump = %+v", got)
	}
	if one.HostKeyPolicy() != "strict" || one.Competitions != nil {
		t.Errorf("1: policy %q, competitions %v", one.HostKeyPolicy(), one.Competitions)
	}
	two := c.ForCompetition("2")
	if got := two.TargetLogin("web"); !reflect.DeepEqual(got, Login{User: "own", IdentityFiles: []string{"/secrets/own"}}) {
		t.Errorf("2 web = %+v, want no server login", got)
	}
	if got := two.Missing("web", true); got != "no user and identity_files or password_file for the jump host of target host web: set it in competitions.2.ssh.default_jump or competitions.2.ssh.hosts.web.jump" {
		t.Errorf("2 jump: %q", got)
	}
	if two.HostKeyPolicy() != "off" {
		t.Errorf("2 takes the server's policy, got %q", two.HostKeyPolicy())
	}
	if got := c.ForCompetition("3").TargetLogin("web"); !reflect.DeepEqual(got, Login{}) {
		t.Errorf("a competition without a section has no logins: %+v", got)
	}
}

func TestCompetitionSectionsAreChecked(t *testing.T) {
	bad := map[string]string{
		"not an id":   `{"server_url": "https://a/api/", "competitions": {"x": {}}}`,
		"off":         `{"server_url": "https://a/api/", "competitions": {"1": {"host_key_checking": "off"}}}`,
		"port":        `{"server_url": "https://a/api/", "competitions": {"1": {"ssh": {"hosts": {"w": {"port": 99999}}}}}}`,
		"unknown key": `{"server_url": "https://a/api/", "competitions": {"1": {"logins": {}}}}`,
	}
	for name, content := range bad {
		if _, err := Load(write(t, "c.json", content)); err == nil {
			t.Errorf("%s: want an error", name)
		}
	}
}
