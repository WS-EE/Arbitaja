//go:build unix

package transport

import (
	"os"
	"os/exec"
	"syscall"
)

func runningAsRoot() bool { return os.Geteuid() == 0 }

// handOver gives the run directory and script to RunAs.
func (l *Local) handOver(dir, file string) error {
	if l.RunAs == nil {
		return nil
	}
	if err := os.Chown(dir, int(l.RunAs.UID), int(l.RunAs.GID)); err != nil {
		return err
	}
	return os.Chown(file, int(l.RunAs.UID), int(l.RunAs.GID))
}

// isolate puts the script in its own process group, so a timeout kills what it started too, and runs it
// as RunAs when set.
func (l *Local) isolate(cmd *exec.Cmd) {
	cmd.SysProcAttr = &syscall.SysProcAttr{Setpgid: true}
	if l.RunAs != nil {
		cmd.SysProcAttr.Credential = &syscall.Credential{Uid: l.RunAs.UID, Gid: l.RunAs.GID, Groups: []uint32{}}
	}
	cmd.Cancel = func() error {
		if cmd.Process == nil {
			return nil
		}
		return syscall.Kill(-cmd.Process.Pid, syscall.SIGKILL)
	}
}
