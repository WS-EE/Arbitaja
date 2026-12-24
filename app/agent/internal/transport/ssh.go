package transport

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"net"
	"os"
	"strconv"
	"time"

	"golang.org/x/crypto/ssh"
)

// SSHLogin is how the agent logs in to a host: from the agent's local configuration, never from Arbitaja.
type SSHLogin struct {
	User string
	Port int
	Auth []ssh.AuthMethod
}

// LoadAuth builds the login methods from private key files and a password; either may be empty.
func LoadAuth(identityFiles []string, password string) ([]ssh.AuthMethod, error) {
	var signers []ssh.Signer
	for _, path := range identityFiles {
		pem, err := os.ReadFile(path)
		if err != nil {
			return nil, fmt.Errorf("reading the SSH key: %w", err)
		}
		signer, err := ssh.ParsePrivateKey(pem)
		if err != nil {
			return nil, fmt.Errorf("the SSH key %s: %w (keys with a passphrase aren't supported)", path, err)
		}
		signers = append(signers, signer)
	}
	var methods []ssh.AuthMethod
	if len(signers) > 0 {
		methods = append(methods, ssh.PublicKeys(signers...))
	}
	if password != "" {
		methods = append(methods, ssh.Password(password),
			ssh.KeyboardInteractive(func(_, _ string, questions []string, _ []bool) ([]string, error) {
				answers := make([]string, len(questions))
				for i := range answers {
					answers[i] = password
				}
				return answers, nil
			}))
	}
	return methods, nil
}

// SSH runs scripts on targets over SSH.
type SSH struct {
	HostKeys       *HostKeys
	ConnectTimeout time.Duration
}

// SSHRun is one run on a target.
type SSHRun struct {
	Address       string // the target's address, as Arbitaja filled it in
	JumpAddress   string // empty when the target is reached directly
	Target        SSHLogin
	Jump          SSHLogin
	Command       string // a fixed command line
	Stdin         []byte
	ObserveStdout func([]byte)
	Timeout       time.Duration
}

// Run connects (through the jump host if there is one), runs the command and waits for it, at most
// run.Timeout. A failure to connect or log in is ErrCannotRun; a script past its timeout is TimedOut.
func (s *SSH) Run(ctx context.Context, run SSHRun) (Raw, error) {
	connectTimeout := s.ConnectTimeout
	if connectTimeout <= 0 {
		connectTimeout = 15 * time.Second
	}
	client, closeAll, err := s.connect(ctx, run, connectTimeout)
	if err != nil {
		return Raw{}, err
	}
	defer closeAll()

	session, err := client.NewSession()
	if err != nil {
		return Raw{}, CannotRun("opening an SSH session on " + run.Address + ": " + err.Error())
	}
	defer session.Close()
	var stdout, stderr limitedBuffer
	stdout.observe = run.ObserveStdout
	session.Stdin = bytes.NewReader(run.Stdin)
	session.Stdout = &stdout
	session.Stderr = &stderr

	started := time.Now()
	if err := session.Start(run.Command); err != nil {
		return Raw{}, CannotRun("starting the script on " + run.Address + ": " + err.Error())
	}
	done := make(chan error, 1)
	go func() { done <- session.Wait() }()

	timer := time.NewTimer(run.Timeout)
	defer timer.Stop()
	var waitErr error
	timedOut := false
	select {
	case waitErr = <-done:
	case <-timer.C:
		timedOut = true
	case <-ctx.Done():
		timedOut = true
	}
	if timedOut {
		_ = session.Signal(ssh.SIGKILL)
		_ = session.Close()
		closeAll()
		raw := output(&stdout, &stderr, started)
		raw.TimedOut, raw.ExitCode = true, -1
		return raw, nil
	}
	raw := output(&stdout, &stderr, started)
	var exitErr *ssh.ExitError
	var missing *ssh.ExitMissingError
	switch {
	case waitErr == nil:
	case errors.As(waitErr, &exitErr):
		raw.ExitCode = exitErr.ExitStatus()
	case errors.As(waitErr, &missing):
		return raw, CannotRun("the SSH connection to " + run.Address + " closed without an exit status")
	default:
		return raw, CannotRun("running the script on " + run.Address + ": " + waitErr.Error())
	}
	return raw, nil
}

func (s *SSH) connect(ctx context.Context, run SSHRun, timeout time.Duration) (*ssh.Client, func(), error) {
	var closers []func() error
	closeAll := func() {
		for i := len(closers) - 1; i >= 0; i-- {
			_ = closers[i]()
		}
		closers = nil
	}
	targetAddr := hostPort(run.Address, run.Target.Port)
	var conn net.Conn
	var err error
	if run.JumpAddress != "" {
		jumpAddr := hostPort(run.JumpAddress, run.Jump.Port)
		jump, jerr := s.handshake(ctx, nil, jumpAddr, "", run.Jump, timeout)
		if jerr != nil {
			return nil, closeAll, CannotRun("jump host " + jumpAddr + ": " + jerr.Error())
		}
		closers = append(closers, jump.Close)
		dialCtx, cancel := context.WithTimeout(ctx, timeout)
		conn, err = jump.DialContext(dialCtx, "tcp", targetAddr)
		cancel()
		if err != nil {
			closeAll()
			return nil, closeAll, CannotRun("reaching " + targetAddr + " through " + jumpAddr + ": " + err.Error())
		}
		client, herr := s.handshake(ctx, conn, targetAddr, jumpAddr, run.Target, timeout)
		if herr != nil {
			closeAll()
			return nil, closeAll, CannotRun(targetAddr + " through " + jumpAddr + ": " + herr.Error())
		}
		closers = append(closers, client.Close)
		return client, closeAll, nil
	}
	client, herr := s.handshake(ctx, nil, targetAddr, "", run.Target, timeout)
	if herr != nil {
		return nil, closeAll, CannotRun(targetAddr + ": " + herr.Error())
	}
	closers = append(closers, client.Close)
	return client, closeAll, nil
}

// handshake dials addr (or uses conn) and logs in, checking the host key; via is the jump host's address.
func (s *SSH) handshake(ctx context.Context, conn net.Conn, addr, via string, login SSHLogin, timeout time.Duration) (*ssh.Client, error) {
	if conn == nil {
		dialer := net.Dialer{Timeout: timeout}
		var err error
		conn, err = dialer.DialContext(ctx, "tcp", addr)
		if err != nil {
			return nil, err
		}
	}
	if len(login.Auth) == 0 {
		conn.Close()
		return nil, errors.New("no SSH key or password is configured for this host")
	}
	_ = conn.SetDeadline(time.Now().Add(timeout))
	config := &ssh.ClientConfig{
		User:              login.User,
		Auth:              login.Auth,
		HostKeyCallback:   s.HostKeys.Callback(via),
		HostKeyAlgorithms: s.HostKeys.Algorithms(addr, via),
		Timeout:           timeout,
	}
	sshConn, chans, reqs, err := ssh.NewClientConn(conn, addr, config)
	if err != nil {
		conn.Close()
		return nil, err
	}
	_ = conn.SetDeadline(time.Time{})
	return ssh.NewClient(sshConn, chans, reqs), nil
}

// hostPort adds the port unless the address already has one.
func hostPort(address string, port int) string {
	if _, _, err := net.SplitHostPort(address); err == nil {
		return address
	}
	if port == 0 {
		port = 22
	}
	return net.JoinHostPort(address, strconv.Itoa(port))
}
