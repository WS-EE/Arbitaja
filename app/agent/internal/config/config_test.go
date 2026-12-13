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
