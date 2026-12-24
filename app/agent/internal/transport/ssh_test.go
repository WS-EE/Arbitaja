//go:build unix

package transport

import (
	"bytes"
	"context"
	"crypto/ed25519"
	"crypto/rand"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"os/exec"
	"strings"
	"sync"
	"testing"
	"time"

	"golang.org/x/crypto/ssh"
)

// testServer is a small SSH server: "exec" runs the command with `sh -c` on this machine, with MARKER in
// its environment; "direct-tcpip" (a jump) connects to the address, or to forward[address] if set.
type testServer struct {
	addr    string
	hostKey ssh.PublicKey
	marker  string
	forward map[string]string
	ln      net.Listener
	wg      sync.WaitGroup
}

func startServer(t *testing.T, user, password, marker string, forward map[string]string) *testServer {
	t.Helper()
	_, priv, _ := ed25519.GenerateKey(rand.Reader)
	signer, err := ssh.NewSignerFromKey(priv)
	if err != nil {
		t.Fatal(err)
	}
	config := &ssh.ServerConfig{
		PasswordCallback: func(c ssh.ConnMetadata, p []byte) (*ssh.Permissions, error) {
			if c.User() == user && string(p) == password {
				return nil, nil
			}
			return nil, errors.New("denied")
		},
	}
	config.AddHostKey(signer)
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	s := &testServer{addr: ln.Addr().String(), hostKey: signer.PublicKey(), marker: marker, forward: forward, ln: ln}
	// The accept loop must have stopped before Wait, or its wg.Add races with the Wait.
	accepting := make(chan struct{})
	t.Cleanup(func() { ln.Close(); <-accepting; s.wg.Wait() })
	go func() {
		defer close(accepting)
		for {
			conn, err := ln.Accept()
			if err != nil {
				return
			}
			s.wg.Add(1)
			go func() { defer s.wg.Done(); s.serve(conn, config) }()
		}
	}()
	return s
}

func (s *testServer) serve(conn net.Conn, config *ssh.ServerConfig) {
	defer conn.Close()
	_, chans, reqs, err := ssh.NewServerConn(conn, config)
	if err != nil {
		return
	}
	go ssh.DiscardRequests(reqs)
	for ch := range chans {
		switch ch.ChannelType() {
		case "session":
			go s.session(ch)
		case "direct-tcpip":
			go s.jump(ch)
		default:
			ch.Reject(ssh.UnknownChannelType, "no")
		}
	}
}

func (s *testServer) session(newCh ssh.NewChannel) {
	ch, reqs, err := newCh.Accept()
	if err != nil {
		return
	}
	defer ch.Close()
	for req := range reqs {
		if req.Type != "exec" {
			req.Reply(false, nil)
			continue
		}
		command := string(req.Payload[4:])
		req.Reply(true, nil)
		cmd := exec.Command("sh", "-c", command)
		cmd.Env = []string{"PATH=/usr/local/bin:/usr/bin:/bin", "MARKER=" + s.marker}
		cmd.Stdin, cmd.Stdout, cmd.Stderr = ch, ch, ch.Stderr()
		status := uint32(0)
		if err := cmd.Run(); err != nil {
			var exit *exec.ExitError
			if errors.As(err, &exit) {
				status = uint32(exit.ExitCode())
			} else {
				status = 255
			}
		}
		payload := make([]byte, 4)
		binary.BigEndian.PutUint32(payload, status)
		ch.SendRequest("exit-status", false, payload)
		return
	}
}

func (s *testServer) jump(newCh ssh.NewChannel) {
	var req struct {
		Host       string
		Port       uint32
		OriginHost string
		OriginPort uint32
	}
	if err := ssh.Unmarshal(newCh.ExtraData(), &req); err != nil {
		newCh.Reject(ssh.ConnectionFailed, "bad request")
		return
	}
	addr := net.JoinHostPort(req.Host, fmt.Sprint(req.Port))
	if to, ok := s.forward[addr]; ok {
		addr = to
	}
	upstream, err := net.Dial("tcp", addr)
	if err != nil {
		newCh.Reject(ssh.ConnectionFailed, err.Error())
		return
	}
	ch, reqs, err := newCh.Accept()
	if err != nil {
		upstream.Close()
		return
	}
	go ssh.DiscardRequests(reqs)
	go func() { io.Copy(upstream, ch); upstream.Close() }()
	io.Copy(ch, upstream)
	ch.Close()
}

func knownLine(host string, key ssh.PublicKey) string {
	return host + " " + strings.TrimSpace(string(ssh.MarshalAuthorizedKey(key)))
}

func login(t *testing.T, user, password string) SSHLogin {
	auth, err := LoadAuth(nil, password)
	if err != nil {
		t.Fatal(err)
	}
	return SSHLogin{User: user, Auth: auth}
}

const command = `sh -c 'eval "$(cat)"' check`

func TestSSHDirectAndThroughOverlappingJumpHosts(t *testing.T) {
	direct := startServer(t, "checker", "pw", "direct", nil)
	target7 := startServer(t, "checker", "pw", "team7", nil)
	target8 := startServer(t, "checker", "pw", "team8", nil)
	// Both competitors' machines are 10.0.0.10:22 behind their own jump host.
	jump7 := startServer(t, "jump", "jpw", "", map[string]string{"10.0.0.10:22": target7.addr})
	jump8 := startServer(t, "jump", "jpw", "", map[string]string{"10.0.0.10:22": target8.addr})
	keys, err := ParseHostKeys([]byte(strings.Join([]string{
		knownLine(KnownName(direct.addr), direct.hostKey),
		knownLine(KnownName(jump7.addr), jump7.hostKey),
		knownLine(KnownName(jump8.addr), jump8.hostKey),
		knownLine(KnownName(jump7.addr)+"/10.0.0.10", target7.hostKey),
		knownLine(KnownName(jump8.addr)+"/10.0.0.10", target8.hostKey),
	}, "\n")))
	if err != nil {
		t.Fatal(err)
	}
	s := &SSH{HostKeys: keys, ConnectTimeout: 5 * time.Second}
	script := []byte("echo \"$MARKER\"; read x; echo \"read:$x\"; exit 2\n")
	cases := []struct{ address, jump, want string }{
		{direct.addr, "", "direct"},
		{"10.0.0.10", jump7.addr, "team7"},
		{"10.0.0.10", jump8.addr, "team8"},
	}
	for _, c := range cases {
		raw, err := s.Run(context.Background(), SSHRun{
			Address: c.address, JumpAddress: c.jump, Target: login(t, "checker", "pw"), Jump: login(t, "jump", "jpw"),
			Command: command, Stdin: script, Timeout: 5 * time.Second,
		})
		if err != nil {
			t.Fatalf("%s via %s: %v", c.address, c.jump, err)
		}
		if got := string(raw.Stdout); got != c.want+"\nread:\n" || raw.ExitCode != 2 {
			t.Fatalf("%s via %s: exit %d, output %q", c.address, c.jump, raw.ExitCode, got)
		}
	}
}

func TestSSHObservesStdoutPastBufferLimit(t *testing.T) {
	target := startServer(t, "checker", "pw", "end", nil)
	keys, err := ParseHostKeys([]byte(knownLine(KnownName(target.addr), target.hostKey)))
	if err != nil {
		t.Fatal(err)
	}
	s := &SSH{HostKeys: keys}
	observed := 0
	raw, err := s.Run(context.Background(), SSHRun{
		Address: target.addr, Target: login(t, "checker", "pw"), Command: command,
		Stdin: []byte(`printf '%1048576s%s' '' "$MARKER"`), Timeout: 10 * time.Second,
		ObserveStdout: func(chunk []byte) { observed += len(chunk) },
	})
	if err != nil {
		t.Fatal(err)
	}
	if raw.TimedOut || raw.ExitCode != 0 {
		t.Fatalf("SSH run failed with exit code %d", raw.ExitCode)
	}
	if !raw.StdoutTruncated || len(raw.Stdout) != MaxOutput || observed != MaxOutput+len("end") {
		t.Fatalf("truncated %v, stored %d, observed %d", raw.StdoutTruncated, len(raw.Stdout), observed)
	}
}

func TestSSHFailuresCannotRun(t *testing.T) {
	target := startServer(t, "checker", "pw", "x", nil)
	other := startServer(t, "checker", "pw", "x", nil)
	keys, _ := ParseHostKeys([]byte(knownLine(KnownName(target.addr), target.hostKey) + "\n" +
		knownLine(KnownName(other.addr), target.hostKey)))
	s := &SSH{HostKeys: keys, ConnectTimeout: 2 * time.Second}
	closed, _ := net.Listen("tcp", "127.0.0.1:0")
	closedAddr := closed.Addr().String()
	closed.Close()
	cases := map[string]SSHRun{
		"wrong password":        {Address: target.addr, Target: login(t, "checker", "nope")},
		"nothing listening":     {Address: closedAddr, Target: login(t, "checker", "pw")},
		"host key mismatch":     {Address: other.addr, Target: login(t, "checker", "pw")},
		"jump host unreachable": {Address: "10.0.0.10", JumpAddress: closedAddr, Target: login(t, "checker", "pw"), Jump: login(t, "j", "j")},
		"no credentials":        {Address: target.addr, Target: SSHLogin{User: "checker"}},
	}
	for name, run := range cases {
		run.Command, run.Timeout = command, 2*time.Second
		if _, err := s.Run(context.Background(), run); !errors.Is(err, ErrCannotRun) {
			t.Fatalf("%s: err = %v, want ErrCannotRun", name, err)
		}
	}
}

func TestSSHTimeout(t *testing.T) {
	target := startServer(t, "checker", "pw", "x", nil)
	keys, _ := ParseHostKeys([]byte(knownLine(KnownName(target.addr), target.hostKey)))
	s := &SSH{HostKeys: keys}
	started := time.Now()
	raw, err := s.Run(context.Background(), SSHRun{
		Address: target.addr, Target: login(t, "checker", "pw"), Command: command,
		Stdin: bytes.NewBufferString("echo started; sleep 5\n").Bytes(), Timeout: 500 * time.Millisecond,
	})
	if err != nil {
		t.Fatal(err)
	}
	if !raw.TimedOut || time.Since(started) > 4*time.Second {
		t.Fatalf("timed out %v after %s", raw.TimedOut, time.Since(started))
	}
}
