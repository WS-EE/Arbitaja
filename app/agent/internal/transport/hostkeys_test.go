package transport

import (
	"crypto/ed25519"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha1"
	"encoding/base64"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"

	"golang.org/x/crypto/ssh"
)

func newKey(t *testing.T) ssh.PublicKey {
	t.Helper()
	pub, _, err := ed25519.GenerateKey(rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	key, err := ssh.NewPublicKey(pub)
	if err != nil {
		t.Fatal(err)
	}
	return key
}

func line(hosts string, key ssh.PublicKey) string {
	return hosts + " " + strings.TrimSpace(string(ssh.MarshalAuthorizedKey(key)))
}

func hashed(name string) string {
	salt := []byte("0123456789abcdefghij")
	mac := hmac.New(sha1.New, salt)
	mac.Write([]byte(name))
	return "|1|" + base64.StdEncoding.EncodeToString(salt) + "|" + base64.StdEncoding.EncodeToString(mac.Sum(nil))
}

func TestHostKeys(t *testing.T) {
	plain, port, team7, team8, star, hash, revoked, other := newKey(t), newKey(t), newKey(t), newKey(t), newKey(t), newKey(t), newKey(t), newKey(t)
	file := strings.Join([]string{
		"# comment",
		line("web.ws.ee,10.1.1.1", plain),
		line("[10.1.1.2]:2222", port),
		line("jump-7.ws.ee/10.0.0.10", team7),
		line("jump-8.ws.ee/10.0.0.10", team8),
		line("*.lab.ws.ee,!secret.lab.ws.ee", star),
		line(hashed("hashed.ws.ee"), hash),
		"@revoked " + line("bad.ws.ee", revoked),
		line("bad.ws.ee", revoked),
		"@cert-authority " + line("*.ws.ee", other),
	}, "\n")
	keys, err := ParseHostKeys([]byte(file))
	if err != nil {
		t.Fatal(err)
	}
	cases := []struct {
		host, via string
		key       ssh.PublicKey
		ok        bool
	}{
		{"web.ws.ee:22", "", plain, true},
		{"10.1.1.1:22", "", plain, true},
		{"WEB.ws.ee:22", "", plain, true},
		{"web.ws.ee:22", "", other, false},
		{"10.1.1.2:2222", "", port, true},
		{"10.1.1.2:22", "", port, false},
		{"10.0.0.10:22", "jump-7.ws.ee:22", team7, true},
		{"10.0.0.10:22", "jump-8.ws.ee:22", team8, true},
		{"10.0.0.10:22", "jump-7.ws.ee:22", team8, false},
		{"10.0.0.10:22", "", team7, false},
		{"pc1.lab.ws.ee:22", "", star, true},
		{"secret.lab.ws.ee:22", "", star, false},
		{"hashed.ws.ee:22", "", hash, true},
		{"bad.ws.ee:22", "", revoked, false},
		{"unknown.ws.ee:22", "", plain, false},
	}
	for _, c := range cases {
		t.Run(fmt.Sprintf("%s via %q", c.host, c.via), func(t *testing.T) {
			err := keys.Callback(c.via)(c.host, nil, c.key)
			if (err == nil) != c.ok {
				t.Fatalf("err = %v, want ok=%v", err, c.ok)
			}
		})
	}
}

func TestPlainLineCountsWhenNoScopedLineExists(t *testing.T) {
	key := newKey(t)
	keys, err := ParseHostKeys([]byte(line("10.0.0.10", key)))
	if err != nil {
		t.Fatal(err)
	}
	if err := keys.Callback("bastion.ws.ee:22")("10.0.0.10:22", nil, key); err != nil {
		t.Fatal(err)
	}
}

func TestEmptyKnownHostsAndComments(t *testing.T) {
	for _, contents := range []string{"", "# reserved\n", "  # first\r\n\n# last"} {
		t.Run(fmt.Sprintf("%q", contents), func(t *testing.T) {
			path := filepath.Join(t.TempDir(), "known_hosts")
			if err := os.WriteFile(path, []byte(contents), 0o600); err != nil {
				t.Fatal(err)
			}
			const host = "web:22"
			first, changed := newKey(t), newKey(t)
			for _, policy := range []Policy{Strict, Off, AcceptNew} {
				keys, err := LoadHostKeys(path, policy)
				if err != nil {
					t.Fatal(err)
				}
				if err := keys.Callback("")(host, nil, first); (err != nil) != (policy == Strict) {
					t.Fatalf("%s, first key: %v", policy, err)
				}
			}
			for _, policy := range []Policy{Strict, AcceptNew} {
				keys, err := LoadHostKeys(path, policy)
				if err != nil {
					t.Fatal(err)
				}
				if err := keys.Callback("")(host, nil, first); err != nil {
					t.Fatalf("%s lost the learned key: %v", policy, err)
				}
				if err := keys.Callback("")(host, nil, changed); err == nil {
					t.Fatalf("%s accepted a changed key", policy)
				}
			}
		})
	}
}

func TestAlgorithmsFollowTheKnownKeys(t *testing.T) {
	ed := newKey(t)
	keys, err := ParseHostKeys([]byte(line("web.ws.ee", ed) + "\n" + line("jump.ws.ee/10.0.0.10", ed)))
	if err != nil {
		t.Fatal(err)
	}
	if got := keys.Algorithms("web.ws.ee:22", ""); len(got) != 1 || got[0] != ssh.KeyAlgoED25519 {
		t.Fatalf("Algorithms = %v", got)
	}
	if got := keys.Algorithms("10.0.0.10:22", "jump.ws.ee:22"); len(got) != 1 || got[0] != ssh.KeyAlgoED25519 {
		t.Fatalf("scoped Algorithms = %v", got)
	}
	if got := keys.Algorithms("unknown:22", ""); len(got) != 0 {
		t.Fatalf("unknown host Algorithms = %v", got)
	}
}

func TestAcceptNewLearnsScopedKeysAndRefusesChangedOnes(t *testing.T) {
	path := filepath.Join(t.TempDir(), "known_hosts") // doesn't exist yet
	keys, err := LoadHostKeys(path, AcceptNew)
	if err != nil {
		t.Fatal(err)
	}
	team7, team8, other := newKey(t), newKey(t), newKey(t)

	if err := keys.Callback("jump-7.ws.ee:22")("10.0.0.10:22", nil, team7); err != nil {
		t.Fatalf("first key of team 7: %v", err)
	}
	// The same address behind another jump host is another machine: its first key is learned too.
	if err := keys.Callback("jump-8.ws.ee:22")("10.0.0.10:22", nil, team8); err != nil {
		t.Fatalf("first key of team 8: %v", err)
	}
	if err := keys.Callback("jump-7.ws.ee:22")("10.0.0.10:22", nil, team7); err != nil {
		t.Fatalf("known key of team 7: %v", err)
	}
	if err := keys.Callback("jump-7.ws.ee:22")("10.0.0.10:22", nil, team8); err == nil {
		t.Fatal("team 8's key was accepted for team 7")
	}
	if err := keys.Callback("")("web.ws.ee:2222", nil, other); err != nil {
		t.Fatalf("first key of a direct host: %v", err)
	}

	// Saved, scoped, and read back by a strict agent.
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"jump-7.ws.ee/10.0.0.10 ", "jump-8.ws.ee/10.0.0.10 ", "[web.ws.ee]:2222 "} {
		if !strings.Contains(string(data), want) {
			t.Errorf("known_hosts lacks %q:\n%s", want, data)
		}
	}
	reread, err := LoadHostKeys(path, Strict)
	if err != nil {
		t.Fatal(err)
	}
	if err := reread.Callback("jump-8.ws.ee:22")("10.0.0.10:22", nil, team8); err != nil {
		t.Fatalf("the saved key isn't accepted: %v", err)
	}
	if algos := reread.Algorithms("10.0.0.10:22", "jump-8.ws.ee:22"); len(algos) != 1 || algos[0] != team8.Type() {
		t.Errorf("algorithms = %v", algos)
	}
}

func TestAcceptNewKeepsKeysInMemoryWhenTheFileCanNotBeWritten(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "missing-dir", "known_hosts")
	keys, err := LoadHostKeys(path, AcceptNew)
	if err != nil {
		t.Fatal(err)
	}
	warnings := 0
	keys.Warn = func(string, ...any) { warnings++ }
	a, b := newKey(t), newKey(t)

	for _, host := range []string{"a.ws.ee:22", "b.ws.ee:22"} {
		if err := keys.Callback("")(host, nil, a); err != nil {
			t.Fatal(err)
		}
	}
	if err := keys.Callback("")("a.ws.ee:22", nil, b); err == nil {
		t.Fatal("a changed key was accepted")
	}
	if warnings != 1 {
		t.Errorf("warned %d times, want once", warnings)
	}
}

func TestStrictNeedsTheFileAndOffAcceptsAnything(t *testing.T) {
	if _, err := LoadHostKeys(filepath.Join(t.TempDir(), "none"), Strict); err == nil {
		t.Error("strict started without known_hosts")
	}
	keys, err := ParseHostKeys(nil)
	if err != nil {
		t.Fatal(err)
	}
	if err := keys.Callback("")("a.ws.ee:22", nil, newKey(t)); err == nil {
		t.Error("strict accepted an unknown host")
	}
	keys.Policy = Off
	if err := keys.Callback("jump.ws.ee:22")("a.ws.ee:22", nil, newKey(t)); err != nil {
		t.Errorf("off refused a host: %v", err)
	}
	if algos := keys.Algorithms("a.ws.ee:22", ""); algos != nil {
		t.Errorf("off asked for %v", algos)
	}
}

// Spec 0042: hand-entered keys win over learned ones for the hosts they name.
func TestTrustedKeysComeBeforeLearned(t *testing.T) {
	dir := t.TempDir()
	trustedKey, learnedKey, otherKey := newKey(t), newKey(t), newKey(t)
	learned := filepath.Join(dir, "learned")
	os.WriteFile(learned, []byte(line("10.0.0.1", learnedKey)+"\n"+line("10.0.0.2", otherKey)+"\n"), 0o600)
	keys, err := LoadHostKeys(learned, AcceptNew)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := keys.Update([]byte(line("10.0.0.1", trustedKey)), AcceptNew, nil); err != nil {
		t.Fatal(err)
	}
	if err := keys.Callback("")("10.0.0.1:22", nil, trustedKey); err != nil {
		t.Errorf("trusted key refused: %v", err)
	}
	if err := keys.Callback("")("10.0.0.1:22", nil, learnedKey); err == nil {
		t.Error("a learned key must not count where a hand-entered one names the host")
	}
	if err := keys.Callback("")("10.0.0.2:22", nil, otherKey); err != nil {
		t.Errorf("learned key refused: %v", err)
	}
	if err := keys.Callback("")("10.0.0.3:22", nil, newKey(t)); err != nil {
		t.Errorf("accept-new: %v", err)
	}
	data, _ := os.ReadFile(learned)
	if !strings.Contains(string(data), "10.0.0.3 ") {
		t.Error("the new key should be appended to the learned file")
	}
	if _, err := keys.Update(nil, Strict, nil); err != nil {
		t.Fatal(err)
	}
	if err := keys.Callback("")("10.0.0.1:22", nil, learnedKey); err != nil {
		t.Errorf("the learned key should count again after removing the trusted key: %v", err)
	}
	if err := keys.Callback("")("10.0.0.4:22", nil, newKey(t)); err == nil {
		t.Error("the new strict policy accepted an unknown key")
	}
}

func TestPendingForgetAcrossUpgrade(t *testing.T) {
	const old = "# forgotten up to 2026-12-24T11:00:00Z\na SHA256:one\nb SHA256:two\n"
	const legacyChange = "# forgotten up to 2026-12-24T11:01:00Z\na SHA256:one\nb SHA256:two\nc SHA256:three\n"
	const upgraded = "# forgotten at 2026-12-24T10:59:00Z\na SHA256:one\n" +
		"# forgotten at 2026-12-24T11:00:00Z\nb SHA256:two\n" +
		"# forgotten at 2026-12-24T11:01:00Z\nc SHA256:three\n"
	for _, current := range []string{legacyChange, upgraded} {
		got := PendingForget([]byte(current), []byte(old))
		if len(got) != 1 || len(got["c"]) != 1 || got["c"][0] != "SHA256:three" {
			t.Fatalf("want only C on upgrade, got %v", got)
		}
	}
}

func TestForgetRemovesOnlyTheNamedKey(t *testing.T) {
	path := filepath.Join(t.TempDir(), "known_hosts-1")
	old, current, other := newKey(t), newKey(t), newKey(t)
	os.WriteFile(path, []byte(strings.Join([]string{
		line("10.0.0.1", old), line("jump/10.0.0.1", current), line("10.0.0.2", other), "",
	}, "\n")), 0o600)
	forget := PendingForget([]byte("# rebuilt\n10.0.0.1 "+ssh.FingerprintSHA256(old)+"\njump/10.0.0.1 SHA256:someOtherKey\nbroken line here\n"), nil)
	removed, err := Forget(path, forget, nil)
	if err != nil || removed != 1 {
		t.Fatalf("removed %d, err %v", removed, err)
	}
	data, _ := os.ReadFile(path)
	if strings.Contains(string(data), strings.TrimSpace(string(ssh.MarshalAuthorizedKey(old)))) {
		t.Error("the forgotten key is still there")
	}
	if !strings.Contains(string(data), "jump/10.0.0.1 ") || !strings.Contains(string(data), "10.0.0.2 ") {
		t.Errorf("other keys must stay:\n%s", data)
	}
	// A key learned again after forgetting has another fingerprint: the old entry doesn't remove it.
	keys, _ := LoadHostKeys(path, AcceptNew)
	fresh := newKey(t)
	if err := keys.Callback("")("10.0.0.1:22", nil, fresh); err != nil {
		t.Fatalf("relearning after forget: %v", err)
	}
	if removed, _ := Forget(path, forget, nil); removed != 0 {
		t.Error("forgetting again removed the newly learned key")
	}
	if removed, err := Forget(filepath.Join(t.TempDir(), "none"), forget, nil); removed != 0 || err != nil {
		t.Errorf("missing file: %d %v", removed, err)
	}
}

// Spec 0042: keys learned while Forget rewrites the file are kept.
func TestForgetDoesNotLoseKeysLearnedMeanwhile(t *testing.T) {
	path := filepath.Join(t.TempDir(), "known_hosts-1")
	gone := newKey(t)
	os.WriteFile(path, []byte(line("10.0.0.1", gone)+"\n"), 0o600)
	forget := PendingForget([]byte("10.0.0.1 "+ssh.FingerprintSHA256(gone)+"\n"), nil)
	keys, err := LoadHostKeys(path, AcceptNew)
	if err != nil {
		t.Fatal(err)
	}
	const learned = 50
	var wg sync.WaitGroup
	for i := 0; i < learned; i++ {
		wg.Add(1)
		go func(i int) {
			defer wg.Done()
			if err := keys.Callback("")(fmt.Sprintf("10.1.0.%d:22", i), nil, newKey(t)); err != nil {
				t.Errorf("learning: %v", err)
			}
		}(i)
		if i%10 == 0 {
			if _, err := Forget(path, forget, nil); err != nil {
				t.Errorf("forget: %v", err)
			}
			// The forgotten key's line comes back each round, as a rebuilt machine would learn it again.
			lock := fileLock(path)
			lock.Lock()
			f, _ := os.OpenFile(path, os.O_APPEND|os.O_WRONLY, 0o600)
			f.WriteString(line("10.0.0.1", gone) + "\n")
			f.Close()
			lock.Unlock()
		}
	}
	wg.Wait()
	data, _ := os.ReadFile(path)
	for i := 0; i < learned; i++ {
		if !strings.Contains(string(data), fmt.Sprintf("10.1.0.%d ", i)) {
			t.Fatalf("the key of 10.1.0.%d was lost:\n%s", i, data)
		}
	}
}
