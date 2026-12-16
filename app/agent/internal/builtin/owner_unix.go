//go:build unix

package builtin

import (
	"os"
	"syscall"
)

// keysOwner is the owner of the keys folder when the agent runs as root: the backend that writes the keys,
// which must read the learned host keys too, while local scripts (local_user) must not. Nil otherwise: the
// files keep the agent's own user.
func keysOwner(dir string) *[2]int {
	if os.Geteuid() != 0 {
		return nil
	}
	info, err := os.Stat(dir)
	if err != nil {
		return nil
	}
	st, ok := info.Sys().(*syscall.Stat_t)
	if !ok {
		return nil
	}
	return &[2]int{int(st.Uid), int(st.Gid)}
}
