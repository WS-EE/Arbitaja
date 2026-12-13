//go:build !unix

package transport

import "os/exec"

func runningAsRoot() bool { return false }

func (l *Local) handOver(dir, file string) error { return nil }

func (l *Local) isolate(cmd *exec.Cmd) {}
