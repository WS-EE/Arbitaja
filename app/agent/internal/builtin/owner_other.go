//go:build !unix

package builtin

// keysOwner: files keep the agent's own user outside Unix.
func keysOwner(string) *[2]int { return nil }
