package runner

import (
	"os"
	"path/filepath"
	"testing"

	"github.com/WS-EE/arbitaja/app/agent/internal/config"
)

// A failed login setup isn't kept: fixing the password file works without restarting the agent (spec 0037).
func TestAFixedPasswordFileIsReadOnTheNextRun(t *testing.T) {
	secret := filepath.Join(t.TempDir(), "password")
	e := &Executor{Config: &config.Config{SSH: config.SSH{Default: config.Login{User: "root", PasswordFile: secret}}}}
	if _, err := e.login("web", false); err == nil {
		t.Fatal("a missing password file must fail")
	}
	if err := os.WriteFile(secret, []byte("s3cret"), 0o600); err != nil {
		t.Fatal(err)
	}
	first, err := e.login("web", false)
	if err != nil {
		t.Fatalf("after fixing the file: %v", err)
	}
	if err := os.Remove(secret); err != nil {
		t.Fatal(err)
	}
	again, err := e.login("web", false)
	if err != nil || again.User != first.User {
		t.Fatalf("a working login is kept: %v", err)
	}
}
